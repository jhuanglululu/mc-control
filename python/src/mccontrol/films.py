"""Pictures of all that is around, and of some time."""

import math
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import time

from . import scripts
from .link import GameError, request
from .options import between
from .pictures import WRITING, waiting

# How long the game may hold a request.
MOST_SECONDS = 600


def _target(path):
    target = Path(path).absolute()
    target.parent.mkdir(parents=True, exist_ok=True)
    return target


def _with_tokens(result):
    # What a picture costs an agent that looks at it: one token for each 28x28 pixels.
    return result | {"tokens": math.ceil(result["width"] / 28) * math.ceil(result["height"] / 28)}


def around(path, *, size=432, now=False, timeout=60, account=None, game="main"):
    """Write one PNG of all six directions: front, right, back above left, up, down, 90 degrees each.

    Each face is labeled with its direction, compass and yaw/pitch, so `look` turns the player to it. The player
    keeps its head still for this, also for the server, and there is no HUD, hand or menu in it. A line over the
    whole says account, tick, time and position. It is for finding out what is where: at 432 pixels, a face shows a
    third of a screenshot's details, and all six cost some 1550 tokens, a screenshot 1300. `size` is the pixels of a
    face, up to the height of the window (720 without --fine).
    """
    result = request(
        "around",
        game=game,
        account=account,
        timeout=timeout + WRITING,
        path=str(_target(path)),
        size=size,
        wait=0 if now else timeout,
    )
    return _with_tokens(result) if result else result


def _span(ticks, during):
    """The fields that say how long to film, and the seconds that this may take."""
    if (ticks is None) == (during is None):
        raise GameError("Say how long with --ticks N, or give a script of steps with --during FILE.")
    if ticks is not None:
        return {"ticks": ticks}, ticks // 20
    steps = scripts.parse(during)
    for step in steps:
        if step["request"]["op"] in ("around", "record"):
            raise GameError(
                f"Line {step['line']}, `{step['text']}`, needs the camera that films. Do it before or after."
            )
    return {"steps": steps}, None


def film(path, *, ticks=None, during=None, info=False, now=False, timeout=60, account=None, game="main"):
    """Write an MP4 of what the player sees, one frame for each tick, once the chunks in view are there.

    With `ticks` it lasts that long, and the account can do other things meanwhile, from another shell or thread.
    `during` is a script as for `run`: the film begins right before its first step and ends with its last one. End
    the script with `wait ticks 20` to see what comes of it. For looking at it yourself, `sheet` is better.
    `info` puts the two lines of `screenshot` over each frame.

    A game draws one account at a time, so pictures of the others wait until the film is over.
    """
    ffmpeg = shutil.which("ffmpeg")
    if ffmpeg is None:
        raise GameError(
            "There is no ffmpeg, which films need. Ask the user to install it (`brew install ffmpeg`), or use "
            "`mcc sheet`, which needs none."
        )
    fields, seconds = _span(ticks, during)
    fields["info"] = info
    target = _target(path)
    size = request("film_size", game=game, account=account, info=info)
    width, height = size["width"], size["height"]
    with tempfile.TemporaryDirectory() as folder:
        pipe, part = Path(folder) / "frames", target.with_name(target.name + ".part")
        try:
            part.touch()
        except OSError as error:
            raise GameError(f"Can't write there: {error}") from error
        os.mkfifo(pipe)
        encoder = subprocess.Popen(
            [
                *(ffmpeg, "-nostdin", "-loglevel", "error", "-y"),
                *("-f", "rawvideo", "-pixel_format", "rgba", "-video_size", f"{width}x{height}"),
                *("-framerate", "20", "-i", pipe),
                # This format, which every player knows, needs even sizes.
                *("-vf", "crop=trunc(iw/2)*2:trunc(ih/2)*2", "-pix_fmt", "yuv420p"),
                *("-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-movflags", "+faststart"),
                *("-f", "mp4", part),
            ],
            stderr=subprocess.PIPE,
            text=True,
        )
        try:
            held = _hold(pipe, encoder)
            try:
                result = _film(fields, seconds, timeout, now, account, game, pipe, width, height)
            except GameError as error:
                # When ffmpeg gives up, the game only knows that nobody reads any more.
                if "Broken pipe" in str(error):
                    errors = encoder.communicate(timeout=10)[1]
                    raise GameError(f"ffmpeg failed: {errors.strip()}") from error
                raise
            finally:
                os.close(held)
            errors = encoder.communicate(timeout=60)[1]
            if encoder.returncode:
                raise GameError(f"ffmpeg failed: {errors.strip()}")
            part.replace(target)
        finally:
            encoder.kill()
            encoder.wait()
            encoder.stderr.close()
            part.unlink(missing_ok=True)
    result = {"path": str(target), "seconds": round((result["ticks"] + 1) / 20, 2), **result}
    return scripts.raise_failed(result, f"\nThe film up to there is {target}.")


def _hold(pipe, encoder):
    """Open the pipe once ffmpeg reads from it. The game would wait forever for an ffmpeg that never does."""
    while True:
        try:
            return os.open(pipe, os.O_WRONLY | os.O_NONBLOCK)
        except OSError:
            if encoder.poll() is not None:
                raise GameError(f"ffmpeg failed: {encoder.stderr.read().strip()}") from None
            time.sleep(0.01)


def _film(fields, seconds, timeout, now, account, game, pipe, width, height):
    return request(
        "film",
        game=game,
        account=account,
        timeout=MOST_SECONDS if seconds is None else timeout + seconds + WRITING,
        pipe=str(pipe),
        width=width,
        height=height,
        wait=0 if now else timeout,
        seconds=MOST_SECONDS - timeout,
        **fields,
    )


def sheet(
    path,
    *,
    ticks=None,
    during=None,
    every=10,
    columns=4,
    width=1344,
    info=False,
    now=False,
    timeout=60,
    account=None,
    game="main",
):
    """Write one PNG with a small picture of every so many ticks, each with its tick, and one of the last.

    `ticks` and `during` are as for `film`. `width` is the pixels of the whole sheet. After 48 pictures it leaves
    out every other one and doubles `every`. `info` adds the position to each.
    """
    fields, seconds = _span(ticks, during)
    target = _target(path)
    result = request(
        "sheet",
        game=game,
        account=account,
        timeout=MOST_SECONDS if seconds is None else timeout + seconds + WRITING,
        path=str(target),
        every=every,
        columns=columns,
        width=width,
        info=info,
        wait=0 if now else timeout,
        seconds=MOST_SECONDS - timeout,
        **fields,
    )
    return scripts.raise_failed(_with_tokens(result), f"\nThe sheet up to there is {target}.")


def _during(run):
    def with_file(path, during, **options):
        return run(path, during=None if during is None else scripts.read(during), **options)

    return with_file


def commands(add):
    command = add("around", around, "write one PNG of all six directions")
    command.add_argument("path")
    command.add_argument("--size", type=between(200, 2000), default=432, help="pixels of a face (432)")
    waiting(command)
    command = add("film", _during(film), "write an MP4 of some ticks or of a script", step=False)
    command.description = film.__doc__
    _length(command)
    command.add_argument("--info", action="store_true", help="two lines over each frame, as in a screenshot")
    command = add("sheet", _during(sheet), "write one PNG with a picture of every few ticks", step=False)
    command.description = sheet.__doc__
    _length(command)
    command.add_argument("--info", action="store_true", help="the position under each tick")
    command.add_argument("--every", type=between(1, 1000), default=10, metavar="K", help="ticks (10)")
    command.add_argument("--columns", type=between(1, 20), default=4, metavar="C")
    command.add_argument("--width", type=between(100, 8000), default=1344, help="of the whole sheet (1344)")


def _length(command):
    command.add_argument("path")
    command.add_argument("--ticks", type=between(1, 6000), metavar="N")
    command.add_argument("--during", metavar="FILE", help="a script as for run, - for standard input")
    waiting(command)
