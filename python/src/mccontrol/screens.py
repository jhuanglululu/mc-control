"""Menus and inventories."""

import re

from .link import GameError, request

KEYS = "enter tab backspace delete up down left right home end".split()


def click(label, y=None, *, button=0, account=None, game="main"):
    """Click on the open screen: a widget by its label, or two GUI coordinates. Button 1 is the right one, 2 the middle."""
    where = {"label": label} if y is None else {"x": label, "y": y}
    return request("click", game=game, account=account, button=button, **where)


def escape(*, account=None, game="main"):
    """Press Esc, which closes the open screen."""
    return request("escape", game=game, account=account)


def type(text, *, clear=False, account=None, game="main"):
    """Type into the text field that has the focus, or into the only one of the open screen: signs, anvils, books,
    dialogs, the search of the creative inventory.

    A line break is Enter, which goes to the next line of a sign. `clear` empties each field first that it comes to.
    The answer has what the fields hold then, and as `refused` what didn't fit or isn't allowed there.
    """
    return request("type", game=game, account=account, text=text, clear=clear)


def key(key, *, account=None, game="main"):
    """Press a key on the open screen, and tell what has the focus then."""
    return request("key", game=game, account=account, key=key)


def _type(text, **options):
    # A shell has no short way to write a line break.
    return type(re.sub(r"\\([n\\])", lambda match: "\n" if match[1] == "n" else "\\", text), **options)


def _click(target, **options):
    if len(target) == 2:
        try:
            target = [float(number) for number in target]
        except ValueError:
            raise GameError(
                'Give two numbers x y, or one label. Quote a label with spaces: "Save and Quit".'
            ) from None
    elif len(target) != 1:
        raise GameError("Give two numbers x y, or one label. Quote a label with spaces.")
    return click(*target, **options)


def commands(add):
    command = add("click", _click, "click a widget of the open screen by its label, or at x y")
    command.add_argument("target", nargs="+", metavar="label | x y")
    command.add_argument("--button", type=int, choices=[0, 1, 2], default=0, help="1 is right, 2 middle")
    add("escape", escape, "press Esc")
    command = add("type", _type, "type into the text field of the open screen")
    command.description = type.__doc__
    command.add_argument(
        "text", help=r"\n is a line break, \\ a backslash; after -- if it begins with a dash"
    )
    command.add_argument("--clear", action="store_true", help="empty the field first")
    command = add("key", key, "press a key on the open screen")
    command.add_argument("key", choices=KEYS, metavar="key", help=", ".join(KEYS))
