"""The `mcc` command. Each topic adds its own subcommands: see `commands` in moving.py for an example."""

import argparse
import json
import sys

from . import accounts, game, moving, pictures, screens

TOPICS = (game, accounts, moving, screens, pictures)


def build_parser():
    parser = argparse.ArgumentParser(
        prog="mcc", description="Play and look through a Minecraft client of its own."
    )
    subparsers = parser.add_subparsers(required=True, metavar="command")

    def add(name, run, help, *, game=True, account=True):
        """Add a subcommand, whose options become the arguments of `run`."""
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


def main():
    arguments = vars(build_parser().parse_args())
    run = arguments.pop("run")
    # These functions take several things of one kind, not a list.
    positional = arguments.pop("keys", ())
    try:
        result = run(*positional, **arguments)
    except (RuntimeError, OSError, ValueError) as error:
        sys.exit(f"mcc: {error}")
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
