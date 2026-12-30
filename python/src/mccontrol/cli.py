"""The `mcc` command. Each topic adds its own subcommands: see `commands` in moving.py for an example."""

import argparse
import json
import sys

from . import accounts, acting, films, game, moving, pictures, screens, scripts, sensing, talking, waiting
from .link import GameError

TOPICS = (game, accounts, moving, acting, screens, talking, sensing, waiting, pictures, films, scripts)
# A value that fits into a line is printed in one.
LINE = 160


class ScriptParser(argparse.ArgumentParser):
    """Raises what is wrong with a line instead of ending the program."""

    def __init__(self, **options):
        super().__init__(**options, add_help=False)

    def error(self, message):
        raise GameError(message)


def build_parser(*, for_script=False):
    """The parser of the command, or of a line in a script, which has only those that can be a step."""
    parser = (ScriptParser if for_script else argparse.ArgumentParser)(
        prog="mcc", description="Play and look through a Minecraft client of its own."
    )
    subparsers = parser.add_subparsers(required=True, metavar="command")

    def add(name, run, help, *, game=True, account=True, step=True):
        """Add a subcommand, whose options become the arguments of `run`. `step`: whether a script can have it."""
        if for_script and not step:
            # Its options have to go somewhere.
            return ScriptParser()
        command = subparsers.add_parser(name, help=help, description=run.__doc__ or help)
        command.set_defaults(run=run)
        if game:
            command.add_argument("--game", default="main", metavar="NAME", help="which game (main)")
        if account:
            command.add_argument(
                "--as",
                dest="account",
                metavar="NAME",
                required=account == "required",
                help="which player" + ("" if account == "required" else ", if several are online"),
            )
        return command

    for topic in TOPICS:
        topic.commands(add)
    return parser


def call(arguments):
    """Run the function of a parsed command."""
    run = arguments.pop("run")
    # These functions take several things of one kind, not a list.
    positional = arguments.pop("keys", ())
    return run(*positional, **arguments)


def layout(value, indent=0):
    """JSON in which what is short stays in one line."""
    line = json.dumps(value, ensure_ascii=False)
    if len(line) + indent <= LINE or not isinstance(value, dict | list) or not value:
        return line
    inner = " " * (indent + 2)
    if isinstance(value, dict):
        parts = [
            f"{inner}{json.dumps(key, ensure_ascii=False)}: {layout(item, indent + 2)}"
            for key, item in value.items()
        ]
        opening, closing = "{", "}"
    else:
        parts = [inner + layout(item, indent + 2) for item in value]
        opening, closing = "[", "]"
    return opening + "\n" + ",\n".join(parts) + "\n" + " " * indent + closing


def main():
    arguments = vars(build_parser().parse_args())
    try:
        result = call(arguments)
    except (RuntimeError, OSError, ValueError) as error:
        sys.exit(f"mcc: {error}")
    print(layout(result))


if __name__ == "__main__":
    main()
