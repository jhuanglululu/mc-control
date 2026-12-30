"""What a player writes to the server."""

from .link import request


def say(message, *, account=None, game="main"):
    """Write a message of at most 256 letters to the chat. For commands there is `command`."""
    return request("say", game=game, account=account, message=message)


def complete(command, *, account=None, game="main"):
    """What the server suggests for the end of a command, as Tab does in the chat. End with a space for the next word.

    A suggestion takes the place of what `replaces` says. It gives the first 50, and how many `more` there are.
    Without any, it says how the command can go on (`usage`), where it stops being one (`wrong`), or that it `runs`.
    """
    return request("complete", game=game, account=account, command=command)


def commands(add):
    command = add("say", say, "write to the chat")
    command.add_argument("message", help="after -- if it begins with a dash")
    command = add("complete", complete, "the server's suggestions for the end of a command")
    command.add_argument("command", help='with its slash, such as "/give @s dia"')
