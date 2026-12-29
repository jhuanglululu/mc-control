"""Several commands in one go, back to back in the game."""

import json
from pathlib import Path
import shlex
import sys

from .link import GameError, collecting, request
from .options import between


def parse(script):
    """Turn a script into steps for the game, or fail with all that is wrong in it."""
    # The commands' own parser, which knows this module too.
    from .cli import build_parser, call

    parser = build_parser(for_script=True)
    steps, errors = [], []
    for number, line in enumerate(script.splitlines(), 1):
        try:
            words = shlex.split(line, comments=True)
            if not words:
                continue
            arguments = vars(parser.parse_args(words))
            if arguments["account"] is not None or arguments["game"] != "main":
                raise GameError(
                    "A step has no --as and no --game. Give them to the command that runs the script."
                )
            with collecting() as requests:
                call(arguments)
        except (RuntimeError, OSError, ValueError) as error:
            errors.append(f"line {number}, `{line.strip()}`: {error}")
        else:
            steps += [{"line": number, "text": line.strip(), "request": one} for one in requests]
    if errors:
        raise GameError("Nothing was done, as the script has errors:\n" + "\n".join(errors))
    if not steps:
        raise GameError("The script has no steps. Write one command in each line, as after `mcc`.")
    return steps


def raise_failed(result, kept=""):
    """Raise the error of what ended a script or a film early, with what the steps before it found."""
    if "failed" not in result:
        if "ended" in result:
            raise GameError(result["ended"] + kept)
        return result
    failed = result["failed"]
    message = f"line {failed['line']}, `{failed['step']}`, begun at tick {failed['tick']}, failed: {failed['error']}"
    if result["steps"]:
        done = "\n".join(json.dumps(step, ensure_ascii=False) for step in result["steps"])
        message += f"\nThese steps are done:\n{done}"
    raise GameError(message + kept)


def run(script, *, timeout=120, account=None, game="main"):
    """Do the steps of a script, one command per line, written as after `mcc`. `#` begins a comment.

    The game runs them back to back: a step begins in the tick in which the one before it ends, and look, look-at,
    slot, command, click and questions take none. A step that fails ends the script. Nothing is done if a line has
    an error. The answer has the tick in which each step began. The last step can still be going on in the server.
    """
    steps = parse(script)
    result = request("run", game=game, account=account, timeout=timeout + 10, steps=steps, seconds=timeout)
    return raise_failed(result)


def read(file):
    return sys.stdin.read() if file == "-" else Path(file).read_text()


def _run(file, **options):
    return run(read(file), **options)


def commands(add):
    command = add("run", _run, "do the steps of a script, back to back", step=False)
    command.description = run.__doc__
    command.add_argument("file", nargs="?", default="-", help="standard input if none is given")
    command.add_argument("--timeout", type=between(1, 580), default=120, help="seconds for all steps (120)")
