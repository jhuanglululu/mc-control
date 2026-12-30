"""Kinds of values that commands take. They are checked before a script begins, so that it doesn't stop halfway."""

import argparse
import math
import re


def between(low, high, number=int):
    def parse(text):
        value = number(text)
        if not low <= value <= high:
            raise argparse.ArgumentTypeError(f"{text} isn't between {low} and {high}")
        return value

    # argparse says "invalid ... value" with this name.
    parse.__name__ = "number"
    return parse


def coordinate(text):
    value = float(text)
    if not math.isfinite(value):
        raise argparse.ArgumentTypeError(f"{text} isn't a coordinate")
    return value


def block_position(text):
    """The number of a block, also from a coordinate inside it: 3.5 is in block 3, and -1.5 in block -2."""
    return math.floor(coordinate(text))


def span(text):
    """Seconds, from "10s", "2m" or "10"."""
    match = re.fullmatch(r"(\d+(?:\.\d+)?)(s|m|)", text)
    if not match:
        raise argparse.ArgumentTypeError(f"{text!r} isn't a time such as 10s or 2m")
    return float(match[1]) * (60 if match[2] == "m" else 1)
