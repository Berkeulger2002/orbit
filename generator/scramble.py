"""Choose a playable shuffled start state and its difficulty."""

from collections import Counter
import hashlib
import random

from generator.par import exact_par

def derived_seed(seed, purpose):
    data = f"orbit-mixed-v3|{seed}|{purpose}".encode("utf-8")
    return int.from_bytes(hashlib.sha256(data).digest()[:8], "big")


def letter_kinds(start, solution, words):
    missing = [
        Counter(
            solution[i]
            for i in word["cells"]
            if start[i] != solution[i]
        )
        for word in words
    ]

    counts = Counter()

    for i, letter in enumerate(start):
        if letter == solution[i]:
            continue

        owning = [
            w for w, word in enumerate(words)
            if i in word["cells"]
        ]
        owning.sort(
            key=lambda w: words[w]["dir"] != "H"
        )

        if any(missing[w][letter] > 0 for w in owning):
            counts["in_word"] += 1

            for w in owning:
                if missing[w][letter] > 0:
                    missing[w][letter] -= 1
                    break
        else:
            counts["elsewhere"] += 1

    return counts


def cyclic_shuffle(solution, rng):
    indices = list(range(len(solution)))
    rng.shuffle(indices)

    chunks = []
    offset = 0

    while offset < len(indices):
        remaining = len(indices) - offset
        sizes = [
            size for size in (2, 3, 4)
            if size <= remaining and remaining - size != 1
        ]
        size = rng.choice(sizes)
        chunks.append(indices[offset:offset + size])
        offset += size

    start = list(solution)

    for chunk in chunks:
        for i, source in enumerate(chunk):
            destination = chunk[(i + 1) % len(chunk)]
            start[destination] = solution[source]

    return start


def valid_start(start, solution, words, min_par=None, max_par=None):
    gifts = round(len(solution) * 0.25)

    correct = {
        i for i, letter in enumerate(start)
        if letter == solution[i]
    }

    if len(correct) != gifts:
        return None

    if any(
            all(start[i] == solution[i] for i in word["cells"])
            for word in words
    ):
        return None

    if any(
            len(correct.intersection(word["cells"]))
            > len(word["cells"]) // 2
            for word in words
    ):
        return None

    kinds = letter_kinds(start, solution, words)

    minimum_in_word = 1 if len(solution) <= 11 else (
        2 if len(solution) <= 15 else 3
    )
    minimum_elsewhere = 1 if len(solution) <= 11 else 2
    if (kinds["in_word"] < minimum_in_word
            or kinds["elsewhere"] < minimum_elsewhere):
        return None

    par = exact_par(start, solution)

    minimum_par = max(2, round(len(solution) * 0.38))
    maximum_par = min(len(solution) - 1, round(len(solution) * 0.75))
    if min_par is not None:
        minimum_par = max(minimum_par, min_par)
    if max_par is not None:
        maximum_par = min(maximum_par, max_par)
    return (start, par, kinds) if minimum_par <= par <= maximum_par else None


def choose_start(solution, words, seed, method, min_par=None, max_par=None):
    rng = random.Random(derived_seed(seed, f"start:{method}"))
    best = None
    attempts = 2500 if method != "target" else 3000

    for index in range(attempts):
        use_cycles = (
                method == "cycles"
                or (method == "target" and index % 2)
        )

        start = (
            cyclic_shuffle(solution, rng)
            if use_cycles
            else rng.sample(solution, len(solution))
        )

        candidate = valid_start(start, solution, words, min_par, max_par)

        if candidate is None:
            continue

        if method != "target":
            return candidate[0], candidate[1]

        _, par, kinds = candidate
        target_par = ((min_par + max_par) / 2 if min_par is not None and max_par is not None
                      else min_par if min_par is not None else max_par if max_par is not None
        else round(len(solution) * 0.55))
        score = (
            -abs(par - target_par),
            kinds["in_word"],
            kinds["elsewhere"],
        )

        if best is None or score > best[0]:
            best = (score, candidate)

    if best is None:
        return None

    return best[1][0], best[1][1]
