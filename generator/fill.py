"""Place approved words into intersecting board slots."""

def make_board(template, rng, words_by_length):
    family, cols, rows, slots = template
    chosen = [None] * len(slots)
    letters = {}

    # Sıradaki yuvaya uygun kelimeyi dener; devamı tıkanırsa seçimi geri alır.
    def fill(index):
        if index == len(slots):
            return True

        _, coords = slots[index]
        options = list(words_by_length.get(len(coords), ()))
        rng.shuffle(options)

        for word in options:
            if word in chosen:
                continue

            if any(
                    point in letters and letters[point] != letter
                    for point, letter in zip(coords, word)
            ):
                continue

            added = [
                point for point in coords
                if point not in letters
            ]

            for point, letter in zip(coords, word):
                letters[point] = letter

            chosen[index] = word

            if fill(index + 1):
                return True

            chosen[index] = None

            for point in added:
                del letters[point]

        return False

    if not fill(0):
        return None

    positions = sorted(
        letters,
        key=lambda point: (point[1], point[0]),
    )
    ids = {
        point: index
        for index, point in enumerate(positions)
    }

    cells = [
        {"id": ids[point], "x": point[0], "y": point[1]}
        for point in positions
    ]

    words = [
        {
            "dir": direction,
            "cells": [ids[point] for point in coords],
        }
        for direction, coords in slots
    ]
    words.sort(key=lambda word: (
        word["cells"][0], word["dir"] == "V"
    ))
    for index, word in enumerate(words):
        word["id"] = index

    solution = [letters[point] for point in positions]

    return family, cols, rows, cells, words, solution
