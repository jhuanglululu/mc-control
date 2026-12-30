"""Waiting for what a server does."""

from .link import GameError, request
from .options import between, coordinate

KINDS = ("chat", "sound", "screen", "no-screen", "near", "hud", "ticks", "drawn")


def wait(what, *value, within=2, new=False, timeout=10, account=None, game="main"):
    """Wait for one of these, and fail after `timeout` seconds with the state as it is:

    chat TEXT: a message that has this text, in chat, a title, a subtitle or the line over the hotbar. All that came
    since the last action began counts, so do something and then wait for its answer, however late. Actions are
    move, walk-to, use, attack, slot, command, say, click, click-slot, type, key, escape and join. With `new`,
    only what comes from now on counts.
    sound ID: a sound that the server played and that has this in its id, as in `sounds`. It counts as chat does.
    screen TITLE: an open screen that has this title, or any without one. no-screen: none is open.
    near X Y Z: the player is `within` this many blocks of a place.
    hud TEXT: this text is in the sidebar, the boss bars or the player list with its header and footer, a line of it
    with its number after a space. What is there already counts.
    ticks N. drawn: the chunks in view are there (pictures wait for that themselves).
    """
    needs = {
        "chat": (1,),
        "sound": (1,),
        "screen": (0, 1),
        "near": (3,),
        "hud": (1,),
        "ticks": (1,),
    }.get(what, (0,))
    if what not in KINDS or len(value) not in needs:
        raise GameError(
            "Wait for chat TEXT, sound ID, screen TITLE, no-screen, near X Y Z, hud TEXT, ticks N or drawn. "
            "Quote a text with spaces."
        )
    fields = {}
    if what in ("chat", "sound", "screen", "hud"):
        fields["text"] = value[0] if value else None
    elif what == "near":
        fields["at"] = [_number(coordinate, text) for text in value]
    elif what == "ticks":
        fields["ticks"] = _number(between(1, 10000), value[0])
        timeout = fields["ticks"] / 20
    return request(
        "wait",
        game=game,
        account=account,
        timeout=int(timeout) + 10,
        what=what,
        within=within,
        new=new,
        seconds=int(timeout),
        **fields,
    )


def _number(parse, value):
    try:
        return parse(value)
    except ValueError:
        raise GameError(f"{value!r} isn't a number.") from None


def _wait(what, value, **options):
    return wait(what, *value, **options)


def commands(add):
    command = add("wait", _wait, "wait for a message, a sound, a screen, a place or some ticks")
    command.description = wait.__doc__
    command.add_argument("what", choices=KINDS)
    command.add_argument("value", nargs="*", metavar="TEXT | ID | TITLE | X Y Z | N")
    command.add_argument("--within", type=float, default=2, metavar="BLOCKS", help="for near (2)")
    command.add_argument(
        "--new", action="store_true", help="for chat and sound: not what came since the last action"
    )
    command.add_argument("--timeout", type=between(1, 500), default=10, help="seconds (10)")
