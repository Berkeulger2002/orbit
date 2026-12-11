"""Validate generated levels and compare board silhouettes."""

from collections import Counter
import json

from generator.par import exact_par
from generator.templates import shape_valid
from generator.words import board_words

def shape_key(points):
    """Treat a board and its rotations/reflections as the same silhouette."""
    points = tuple(points)
    variants = []
    for swap in (False, True):
        for x_sign in (-1, 1):
            for y_sign in (-1, 1):
                rotated = [(x_sign * (y if swap else x),
                            y_sign * (x if swap else y)) for x, y in points]
                left = min(x for x, _ in rotated)
                top = min(y for _, y in rotated)
                variants.append(tuple(sorted((x - left, y - top) for x, y in rotated)))
    return min(variants)


def parse_excluded_shapes(raw):
    shapes = json.loads(raw)
    if not isinstance(shapes, list) or len(shapes) > 3:
        raise ValueError("Dışlanan şekiller en fazla üç tahta içermeli")
    for shape in shapes:
        if (not isinstance(shape, list) or not 15 <= len(shape) <= 20
                or any(not isinstance(point, list) or len(point) != 2
                       or any(type(value) is not int or not 0 <= value <= 7
                              for value in point) for point in shape)):
            raise ValueError("Dışlanan şekil koordinatları geçersiz")
    return shapes


def check_candidate(level):
    cells_by_id = {cell["id"]: (cell["x"], cell["y"]) for cell in level["cells"]}
    if set(cells_by_id) != set(range(len(level["cells"]))) or len(set(cells_by_id.values())) != len(cells_by_id):
        raise ValueError("Hücre kimlikleri veya koordinatları geçersiz")
    if (len(level["solution"]) != len(cells_by_id)
            or len(level["start"]) != len(cells_by_id)
            or Counter(level["start"]) != Counter(level["solution"])):
        raise ValueError("Başlangıç ve çözüm harfleri uyuşmuyor")
    slots = []
    for word in level["words"]:
        coords = [cells_by_id[index] for index in word["cells"]]
        if word["dir"] == "H":
            if any(y != coords[0][1] for _, y in coords) or any(
                    b[0] - a[0] != 1 for a, b in zip(coords, coords[1:])):
                raise ValueError("Yatay kelime hücreleri bitişik değil")
        elif word["dir"] == "V":
            if any(x != coords[0][0] for x, _ in coords) or any(
                    b[1] - a[1] != 1 for a, b in zip(coords, coords[1:])):
                raise ValueError("Dikey kelime hücreleri bitişik değil")
        else:
            raise ValueError("Kelime yönü geçersiz")
        slots.append((word["dir"], coords))
    if not shape_valid(slots):
        raise ValueError("Tahta şablonunun komşuluk kuralı geçersiz")
    words = board_words(level)
    if level.get("generation") and level["generation"].get("words") != words:
        raise ValueError("Kaydedilen kelime listesi tahta çözümüyle eşleşmiyor")
    cells = len(level["cells"])
    if not 4 <= len(words) <= 5 or any(not 3 <= len(word) <= 6 for word in words):
        raise ValueError("Aday 4–5 adet, 3–6 harfli kelime içermeli")
    if not 15 <= cells <= 20:
        raise ValueError("Tahta 15–20 hücre içermeli")
    par = exact_par(level["start"], level["solution"])
    if level["par"] != par or not 8 <= par <= 11:
        raise ValueError("Par 8–11 aralığında ve gerçek en az takasa eşit olmalı")
    if level["budget"] != par + 5:
        raise ValueError("Hamle hakkı par + 5 olmalı")
    gifts = sum(a == b for a, b in zip(level["start"], level["solution"]))
    if gifts != round(cells * 0.25):
        raise ValueError("Hediye hücre oranı yaklaşık %25 olmalı")
    if len(set(words)) != len(words):
        raise ValueError("Aynı kelime bir tahtada iki kez kullanılamaz")
    return words
