"""Menus and inventories."""

from .link import GameError, request


def click(label, y=None, *, button=0, account=None, game="main"):
    """Click on the open screen: a widget by its label, or two GUI coordinates. Button 1 is the right one, 2 the middle."""
    where = {"label": label} if y is None else {"x": label, "y": y}
    return request("click", game=game, account=account, button=button, **where)


def escape(*, account=None, game="main"):
    """Press Esc, which closes the open screen."""
    return request("escape", game=game, account=account)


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
