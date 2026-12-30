"""What a player sees."""

import argparse
from pathlib import Path

from .link import request

CAMERAS = ("FIRST_PERSON", "THIRD_PERSON_BACK", "THIRD_PERSON_FRONT")
# Reading back and writing the last picture, once everything is drawn.
WRITING = 10


def view(
    *,
    hud=None,
    hitboxes=None,
    chunk_borders=None,
    fov=None,
    distance=None,
    camera=None,
    account=None,
    game="main",
):
    """Show or hide the HUD and hand, and set the field of view, the render distance and the camera (see CAMERAS).

    `hitboxes` are the boxes of entities, also of interactions, with a line to where each looks. Entities that are
    invisible have none. `chunk_borders` are the lines around chunks and sections. Both are what the game's F3+B and
    F3+G show, in all pictures of this account only.
    """
    fields = {
        "hud": hud,
        "hitboxes": hitboxes,
        "chunk_borders": chunk_borders,
        "fov": fov,
        "distance": distance,
        "camera": camera,
    }
    return request("view", game=game, account=account, **fields)


def screenshot(path, *, info=True, now=False, timeout=60, account=None, game="main"):
    """Write a PNG of what the player sees, once the chunks in view are there. `now` takes what there is.

    Two lines over the picture say account, tick, time, position and direction, and what is under the crosshair, all
    of the moment of the picture. They make it higher and cover nothing. Without `info` they are left out.
    """
    target = Path(path).absolute()
    target.parent.mkdir(parents=True, exist_ok=True)
    wait = 0 if now else timeout
    return request(
        "screenshot",
        game=game,
        account=account,
        timeout=timeout + WRITING,
        path=str(target),
        info=info,
        wait=wait,
    )


def record(folder, frames, *, shrink=2, now=False, timeout=60, account=None, game="main"):
    """Write a picture of each of the next ticks to a folder, 0000.png onward.

    It begins once the chunks in view are there and returns once all are written, so call it from a thread to act
    meanwhile. The picture's size has to be a multiple of `shrink`.
    """
    target = Path(folder).absolute()
    target.mkdir(parents=True, exist_ok=True)
    return request(
        "record",
        game=game,
        account=account,
        timeout=timeout + frames // 20 + WRITING,
        folder=str(target),
        frames=frames,
        shrink=shrink,
        wait=0 if now else timeout,
    )


def wait_drawn(*, timeout=60, account=None, game="main"):
    """Wait until the chunks in view are there. Pictures do that themselves."""
    return request("wait_drawn", game=game, account=account, timeout=timeout + WRITING, wait=timeout)


def commands(add):
    command = add("view", view, "HUD, field of view, render distance and camera")
    command.add_argument("--hud", action=argparse.BooleanOptionalAction)
    command.add_argument("--hitboxes", action=argparse.BooleanOptionalAction, help="boxes of entities")
    command.add_argument("--chunk-borders", action=argparse.BooleanOptionalAction)
    command.add_argument("--fov", type=int)
    command.add_argument("--distance", type=int)
    command.add_argument("--camera", choices=CAMERAS)
    command = add("screenshot", screenshot, "write a PNG of what the player sees")
    command.add_argument("path")
    command.add_argument(
        "--no-info", dest="info", action="store_false", help="without the two lines of text over the picture"
    )
    waiting(command)
    command = add("record", record, "write a picture of each of the next ticks", step=False)
    command.add_argument("folder")
    command.add_argument("frames", type=int)
    command.add_argument("--shrink", type=int, default=2, help="divides the size")
    waiting(command)
    command = add("wait-drawn", wait_drawn, "wait until the chunks in view are there")
    command.add_argument("--timeout", type=int, default=60)


def waiting(command):
    command.add_argument("--now", action="store_true", help="don't wait for chunks")
    command.add_argument("--timeout", type=int, default=60, help="seconds to wait for chunks")
