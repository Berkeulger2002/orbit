"""Ready-made and freeform board shapes."""

from itertools import product

def templates():
    result = []

    # Kısa bulmacalar: iki kelime tek bir noktada kesişir.
    for horizontal in (3, 4, 5, 6):
        for vertical in (3, 4, 5, 6, 7):
            for cross_x in sorted({1, horizontal - 2}):
                for cross_y in sorted({1, vertical - 2}):
                    slots = [
                        ("H", [(x, cross_y) for x in range(horizontal)]),
                        ("V", [(cross_x, y) for y in range(vertical)]),
                    ]
                    result.append(("cross", horizontal, vertical, slots))

    # Üç kelimeli çatal: üst yataya iki ayrı dikey kol bağlanır.
    for width in (4, 5, 6):
        for left, right in ((0, width - 1), (1, width - 1)):
            if right - left < 2:
                continue
            for first, second in ((3, 4), (4, 5), (5, 3)):
                slots = [
                    ("H", [(x, 0) for x in range(width)]),
                    ("V", [(left, y) for y in range(first)]),
                    ("V", [(right, y) for y in range(second)]),
                ]
                result.append(("fork", width, max(first, second), slots))

    # Üç kelimeli zincir: iki yatay, aradaki dikeyle bağlanır.
    for top, bottom, height in ((4, 3, 3), (5, 4, 5), (6, 5, 4),
                                (3, 5, 6), (4, 6, 7)):
        for trunk_x in (1, 2):
            if trunk_x >= top:
                continue
            slots = [
                ("H", [(x, 0) for x in range(top)]),
                ("V", [(trunk_x, y) for y in range(height)]),
                ("H", [(x, height - 1) for x in range(bottom)]),
            ]
            result.append(("chain", max(top, bottom), height, slots))

    # Yatay 5, dikey 7, yatay 4, yatay 3.
    for top_left in (0, 1):
        for trunk_x in range(1, 5):
            if not (top_left <= trunk_x < top_left + 5):
                continue

            for middle_left in range(
                    max(0, trunk_x - 3),
                    min(trunk_x, 2) + 1,
            ):
                for bottom_left in range(
                        max(0, trunk_x - 2),
                        min(trunk_x, 3) + 1,
                ):
                    slots = [
                        ("H", [(top_left + x, 0) for x in range(5)]),
                        ("V", [(trunk_x, y) for y in range(7)]),
                        ("H", [(middle_left + x, 3) for x in range(4)]),
                        ("H", [(bottom_left + x, 6) for x in range(3)]),
                    ]
                    result.append(("tower", 6, 7, slots))

    # Yatay 6 ve aşağıya uzanan 3, 4, 5 harfli kollar.
    for xs in ((0, 2, 4), (0, 2, 5), (0, 3, 5), (1, 3, 5)):
        for lengths in (
                (3, 4, 5),
                (3, 5, 4),
                (4, 3, 5),
                (4, 5, 3),
                (5, 3, 4),
                (5, 4, 3),
        ):
            slots = [("H", [(x, 0) for x in range(6)])]
            slots += [
                ("V", [(x, y) for y in range(length)])
                for x, length in zip(xs, lengths)
            ]
            result.append(("comb", 6, 5, slots))

    # Kelimelerin sırayla birbirine bağlandığı kıvrımlı şekil.
    for trunk_x in (0, 5):
        middle_left = 0 if trunk_x == 0 else 2

        for tail_x in (2, 3):
            slots = [
                ("H", [(x, 0) for x in range(6)]),
                ("V", [(trunk_x, y) for y in range(5)]),
                ("H", [(middle_left + x, 4) for x in range(4)]),
                ("V", [(tail_x, 4 + y) for y in range(3)]),
            ]
            result.append(("bend", 6, 7, slots))

    # İki yatay ve iki dikey kelimenin dört köşede kesiştiği merdiven.
    for width in (5, 6):
        for height in (4, 5, 6):
            slots = [
                ("H", [(x, 0) for x in range(width)]),
                ("V", [(0, y) for y in range(height)]),
                ("V", [(width - 1, y) for y in range(height)]),
                ("H", [(x, height - 1) for x in range(width)]),
            ]
            result.append(("ladder", width, height, slots))

    # Üst ve orta köprü kelimeleri iki dikey ayağı bağlar;
    # ayaklar köprünün altında devam eder.
    for height in (5, 6):
        for middle_y in (2, 3):
            slots = [
                ("H", [(x, 0) for x in range(6)]),
                ("V", [(0, y) for y in range(height)]),
                ("V", [(5, y) for y in range(height)]),
                ("H", [(x, middle_y) for x in range(6)]),
            ]
            result.append(("bridge", 6, height, slots))

    # Dikey gövdeye üç ayrı yatay dal bağlanır.
    for right in (False, True):
        for lengths in ((3, 4, 5), (5, 3, 4), (4, 5, 3)):
            trunk_x = 5 if right else 0
            slots = [("V", [(trunk_x, y) for y in range(6)])]
            slots += [
                ("H", [(6 - length + x if right else x, y)
                       for x in range(length)])
                for y, length in zip((0, 2, 5), lengths)
            ]
            # Okuma sırası: en üst yatay, gövde, diğer yataylar.
            slots = [slots[1], slots[0], *slots[2:]]
            result.append(("spine", 6, 6, slots))

    # Beş kelime: dikey gövde ve birbirinden ayrı dört yatay dal.
    for trunk_x in (1, 2, 3, 4):
        for lengths in ((3, 4, 5, 6), (6, 3, 4, 5),
                        (5, 6, 3, 4), (4, 5, 6, 3)):
            slots = [("V", [(trunk_x, y) for y in range(7)])]
            for y, length in zip((0, 2, 4, 6), lengths):
                left = min(max(0, trunk_x - length // 2), 6 - length)
                slots.append(("H", [(left + x, y) for x in range(length)]))
            result.append(("star", 6, 7, slots))

    # Yeni iki şekil: karşılıklı kollar ve beş kelimelik basamak.
    for mirror in (False, True):
        flip = (lambda x: 5 - x) if mirror else (lambda x: x)
        fan = [
            ("H", [(x, 3) for x in range(6)]),
            ("V", [(flip(0), y) for y in range(1, 4)]),
            ("V", [(flip(2), y) for y in range(3, 8)]),
            ("V", [(flip(5), y) for y in range(4)]),
        ]
        result.append(("fan", 6, 8, fan))
        steps = [
            ("H", [(flip(x), 0) for x in range(4)]),
            ("V", [(flip(3), y) for y in range(4)]),
            ("H", [(flip(x), 3) for x in range(3, 6)]),
            ("V", [(flip(5), y) for y in range(3, 7)]),
            ("H", [(flip(x), 6) for x in range(2, 6)]),
        ]
        if mirror:
            steps = [(d, list(reversed(c)) if d == "H" else c) for d, c in steps]
        result.append(("steps", 6, 7, steps))

    # Beş kelimelik merdiven: yatay ve dikey sözcükler sırayla bağlanır.
    for top, middle in ((3, 3), (3, 4), (4, 3)):
        for first_height in range(3, 7):
            for second_height in range(3, 7):
                bottom_y = first_height + second_height - 2
                if bottom_y >= 8:
                    continue
                for bottom in range(3, 7):
                    if not 15 <= top + middle + first_height + second_height + bottom - 4 <= 20:
                        continue
                    first_x = top - 1
                    second_x = first_x + middle - 1
                    if second_x - bottom + 1 < 0:
                        continue
                    slots = [
                        ("H", [(x, 0) for x in range(top)]),
                        ("V", [(first_x, y) for y in range(first_height)]),
                        ("H", [(first_x + x, first_height - 1)
                               for x in range(middle)]),
                        ("V", [(second_x, first_height - 1 + y)
                               for y in range(second_height)]),
                        ("H", [(second_x - bottom + 1 + x, bottom_y)
                               for x in range(bottom)]),
                    ]
                    if shape_valid(slots):
                        result.append(("steps", 6, bottom_y + 1, slots))

    # Beş kelimelik tarak: son kol karşı yöne uzanır.
    for mirror in (False, True):
        for down_lengths in product((3, 4), repeat=3):
            for up_length in (3, 4, 5):
                if not 15 <= 6 + sum(down_lengths) + up_length - 4 <= 20:
                    continue
                flip = (lambda x: 5 - x) if mirror else (lambda x: x)
                slots = [("H", [(x, 4) for x in range(6)])]
                slots.extend(("V", [(flip(x), 4 + y) for y in range(length)])
                             for x, length in zip((0, 2, 4), down_lengths))
                slots.append(("V", [(flip(5), 4 - y)
                                    for y in range(up_length - 1, -1, -1)]))
                if shape_valid(slots):
                    result.append(("comb", 6, 8, slots))

    # Beş kelimelik köprü: iki dikey ayak ve üç yatay bağlantı.
    for width in (4, 5):
        for height in (5, 6):
            for middle_y in range(2, height - 2):
                slots = [
                    ("V", [(0, y) for y in range(height)]),
                    ("V", [(width - 1, y) for y in range(height)]),
                    ("H", [(x, 0) for x in range(width)]),
                    ("H", [(x, middle_y) for x in range(width)]),
                    ("H", [(x, height - 1) for x in range(width)]),
                ]
                if shape_valid(slots):
                    result.append(("bridge", width, height, slots))

    # Kısa orta bağlantı, köprüye farklı bir siluet verir.
    for width, height in ((5, 5), (5, 6), (6, 5)):
        for middle_y in range(2, height - 2):
            for right in (False, True):
                start_x = width - 3 if right else 0
                slots = [
                    ("V", [(0, y) for y in range(height)]),
                    ("V", [(width - 1, y) for y in range(height)]),
                    ("H", [(x, 0) for x in range(width)]),
                    ("H", [(start_x + x, middle_y) for x in range(3)]),
                    ("H", [(x, height - 1) for x in range(width)]),
                ]
                if shape_valid(slots):
                    result.append(("bridge", width, height, slots))

    return result


def shape_valid(slots):
    occupied = set()
    directional = set()
    edges = set()

    for direction, coords in slots:
        for point in coords:
            if (direction, point) in directional:
                return False
            directional.add((direction, point))
            occupied.add(point)
        edges.update(
            frozenset((first, second))
            for first, second in zip(coords, coords[1:])
        )

    for x, y in occupied:
        for neighbour in ((x + 1, y), (x, y + 1)):
            if (neighbour in occupied
                    and frozenset(((x, y), neighbour)) not in edges):
                return False
    return True


def freeform_template(rng, word_count, min_length=3, max_length=6, lengths=None,
                      max_rows=8):
    for _ in range(40):
        remaining = list(lengths) if lengths else None
        if remaining is not None:
            rng.shuffle(remaining)
        direction = rng.choice(("H", "V"))
        possible = ([n for n in remaining if n <= 6] if remaining is not None
                    else list(range(min_length, max_length + 1)))
        if not possible:
            continue
        length = rng.choice(possible)
        if remaining is not None:
            remaining.remove(length)
        x = rng.randrange(7 - length) if direction == "H" else rng.randrange(6)
        y = (rng.randrange(max_rows) if direction == "H"
             else rng.randrange(max_rows + 1 - length))
        first = [
            (x + index, y) if direction == "H" else (x, y + index)
            for index in range(length)
        ]
        slots = [(direction, first)]

        for _ in range(word_count - 1):
            occupied = sorted({point for _, coords in slots for point in coords})
            occupied_set = set(occupied)
            used = {
                (existing_direction, point)
                for existing_direction, coords in slots
                for point in coords
            }
            for _ in range(220):
                new_direction = rng.choice(("H", "V"))
                anchors = [
                    point for point in occupied
                    if (new_direction, point) not in used
                ]
                if not anchors:
                    continue

                anchor_x, anchor_y = rng.choice(anchors)
                possible = ([n for n in remaining if n <= 6] if remaining is not None
                            else list(range(min_length, max_length + 1)))
                if not possible:
                    continue
                new_length = rng.choice(possible)
                crossing_at = rng.randrange(new_length)
                start_x = anchor_x - crossing_at if new_direction == "H" else anchor_x
                start_y = anchor_y if new_direction == "H" else anchor_y - crossing_at
                end_x = start_x + (new_length - 1 if new_direction == "H" else 0)
                end_y = start_y + (new_length - 1 if new_direction == "V" else 0)
                if start_x < 0 or start_y < 0 or end_x >= 6 or end_y >= max_rows:
                    continue

                coords = [
                    (start_x + index, start_y) if new_direction == "H"
                    else (start_x, start_y + index)
                    for index in range(new_length)
                ]
                new_cells = set(coords) - occupied_set
                if len(new_cells) < (1 if new_length == 2 else 2) or not shape_valid(
                        [*slots, (new_direction, coords)]):
                    continue
                slots.append((new_direction, coords))
                if remaining is not None:
                    remaining.remove(new_length)
                break
            else:
                break
        else:
            points = [point for _, coords in slots for point in coords]
            left = min(x for x, _ in points)
            top = min(y for _, y in points)
            normalised = [
                (direction, [(x - left, y - top) for x, y in coords])
                for direction, coords in slots
            ]
            cols = max(x for _, coords in normalised for x, _ in coords) + 1
            rows = max(y for _, coords in normalised for _, y in coords) + 1
            return "freeform", cols, rows, normalised

    return None


ALL_TEMPLATES = [template for template in templates()
                 if len(template[3]) == 5
                 and all(3 <= len(coords) <= 6 for _, coords in template[3])
                 and 15 <= len({point for _, coords in template[3]
                                for point in coords}) <= 20]


TEMPLATES = list(enumerate(ALL_TEMPLATES))
