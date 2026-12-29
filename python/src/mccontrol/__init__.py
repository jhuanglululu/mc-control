"""Play and look through a Minecraft client of its own. The functions have the names of the `mcc` commands."""

from .accounts import join, leave, state, wait_for
from .game import list, quit, start
from .link import GameError
from .moving import command, look, move, slot, stop
from .pictures import record, screenshot, view, wait_drawn
from .screens import click, escape

__all__ = [
    "GameError",
    "click",
    "command",
    "escape",
    "join",
    "leave",
    "list",
    "look",
    "move",
    "quit",
    "record",
    "screenshot",
    "slot",
    "start",
    "state",
    "stop",
    "view",
    "wait_drawn",
    "wait_for",
]
