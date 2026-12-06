#!/usr/bin/env python3
"""Generates the built-in picture questions: questions/images/*.png and questions/pictures.json.

Pure Python (no Pillow). Re-running gives the same files (fixed random seed), so the pictures can be reviewed in git.
Every answer is known from how the picture is drawn, so no answer key can be wrong by typing.

    python scripts/make-pictures.py
"""
import json
import os
import random
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "questions", "images")
W, H = 400, 200
BG = (255, 255, 255)
COLORS = {  # key: (rgb, zh, en)
    "red": ((220, 40, 40), "红色", "red"),
    "blue": ((40, 90, 220), "蓝色", "blue"),
    "green": ((40, 170, 70), "绿色", "green"),
    "yellow": ((245, 200, 20), "黄色", "yellow"),
}
rnd = random.Random(20261206)


class Canvas:
    def __init__(self):
        self.px = [[BG] * W for _ in range(H)]

    def fill(self, inside, color):
        for y in range(H):
            row = self.px[y]
            for x in range(W):
                if inside(x + 0.5, y + 0.5):
                    row[x] = color

    def circle(self, cx, cy, r, color):
        self.fill(lambda x, y: (x - cx) ** 2 + (y - cy) ** 2 <= r * r, color)

    def rect(self, x0, y0, x1, y1, color):
        self.fill(lambda x, y: x0 <= x <= x1 and y0 <= y <= y1, color)

    def triangle(self, ax, ay, bx, by, cx, cy, color):
        def s(px, py, qx, qy, rx, ry):
            return (px - rx) * (qy - ry) - (qx - rx) * (py - ry)

        def inside(x, y):
            d1, d2, d3 = s(x, y, ax, ay, bx, by), s(x, y, bx, by, cx, cy), s(x, y, cx, cy, ax, ay)
            return not ((d1 < 0 or d2 < 0 or d3 < 0) and (d1 > 0 or d2 > 0 or d3 > 0))
        self.fill(inside, color)

    def save(self, name):
        raw = b"".join(b"\x00" + bytes(v for p in row for v in p) for row in self.px)

        def chunk(tag, data):
            body = tag + data
            return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

        png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 2, 0, 0, 0))
               + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
        with open(os.path.join(OUT, name), "wb") as f:
            f.write(png)


def spots(n, r):
    """n non-overlapping centres inside the picture."""
    out = []
    tries = 0
    while len(out) < n:
        tries += 1
        assert tries < 20000
        x, y = rnd.randint(r + 6, W - r - 6), rnd.randint(r + 6, H - r - 6)
        if all((x - a) ** 2 + (y - b) ** 2 > (2 * r + 8) ** 2 for a, b in out):
            out.append((x, y))
    return out


def numbers(correct, lo=1, hi=12):
    pool = [v for v in range(max(lo, correct - 3), min(hi, correct + 3) + 1) if v != correct]
    opts = [correct] + rnd.sample(pool, 3)
    rnd.shuffle(opts)
    return opts


def question(qid, subject, age, diff, image, zh, en, opts, answer, ez, ee):
    """opts: list of (zh, en); answer: index into opts."""
    return {
        "id": qid, "subject": subject, "age": age, "difficulty": diff, "image": image,
        "q": {"zh": zh, "en": en},
        "options": [{"zh": a, "en": b} for a, b in opts],
        "answer": answer,
        "explain": {"zh": ez, "en": ee},
        "tags": ["picture"],
    }


def main():
    os.makedirs(OUT, exist_ok=True)
    qs = []
    ckeys = list(COLORS)

    # 1. Count the dots (ages 6-7), one colour.
    for n, age in [(2, 6), (3, 6), (4, 6), (5, 6), (6, 6), (7, 7), (8, 7), (9, 7)]:
        key = ckeys[n % 4]
        img = "count-%s-%d.png" % (key, n)
        cv = Canvas()
        for x, y in spots(n, 20):
            cv.circle(x, y, 20, COLORS[key][0])
        cv.save(img)
        opts = numbers(n)
        qs.append(question("pic-count-%d" % n, "math", age, 1 if n <= 5 else 2, img,
                           "图里有几个%s圆点？" % COLORS[key][1], "How many %s dots are in the picture?" % COLORS[key][2],
                           [(str(o), str(o)) for o in opts], opts.index(n),
                           "数一数，一共有 %d 个。" % n, "Count them: there are %d." % n))

    # 2. Two colours: how many altogether (age 8), how many more (age 9).
    for i, (a, b) in enumerate([(3, 4), (5, 2), (4, 4), (6, 3)]):
        ka, kb = "red", "blue"
        img = "two-%d-%d.png" % (a, b)
        cv = Canvas()
        pts = spots(a + b, 17)
        for j, (x, y) in enumerate(pts):
            cv.circle(x, y, 17, COLORS[ka][0] if j < a else COLORS[kb][0])
        cv.save(img)
        tot = a + b
        opts = numbers(tot, 2, 14)
        qs.append(question("pic-total-%d-%d" % (a, b), "math", 8, 2, img,
                           "红色和蓝色的圆点一共有几个？", "How many red and blue dots are there altogether?",
                           [(str(o), str(o)) for o in opts], opts.index(tot),
                           "%d + %d = %d" % (a, b, tot), "%d + %d = %d" % (a, b, tot)))
    for a, b in [(7, 3), (8, 5), (9, 4), (6, 2)]:
        img = "diff-%d-%d.png" % (a, b)
        cv = Canvas()
        pts = spots(a + b, 15)
        for j, (x, y) in enumerate(pts):
            cv.circle(x, y, 15, COLORS["red"][0] if j < a else COLORS["blue"][0])
        cv.save(img)
        d = a - b
        opts = numbers(d, 1, 10)
        qs.append(question("pic-diff-%d-%d" % (a, b), "math", 9, 3, img,
                           "红色圆点比蓝色圆点多几个？", "How many more red dots are there than blue dots?",
                           [(str(o), str(o)) for o in opts], opts.index(d),
                           "红色 %d 个，蓝色 %d 个，%d - %d = %d。" % (a, b, a, b, d),
                           "Red %d, blue %d: %d - %d = %d." % (a, b, a, b, d)))

    # 3. Shapes (age 6-7).
    shapes = [("circle", "圆形", "circle"), ("square", "正方形", "square"),
              ("triangle", "三角形", "triangle"), ("rectangle", "长方形", "rectangle")]
    for k, (key, zh, en) in enumerate(shapes):
        img = "shape-%s.png" % key
        cv = Canvas()
        col = COLORS[ckeys[k]][0]
        if key == "circle":
            cv.circle(200, 100, 85, col)
        elif key == "square":
            cv.rect(120, 20, 280, 180, col)
        elif key == "triangle":
            cv.triangle(200, 15, 100, 185, 300, 185, col)
        else:
            cv.rect(60, 50, 340, 150, col)
        cv.save(img)
        order = shapes[:]
        rnd.shuffle(order)
        qs.append(question("pic-shape-%s" % key, "math", 6 if key in ("circle", "square") else 7, 1, img,
                           "这是什么形状？", "What shape is this?",
                           [(s[1], s[2]) for s in order], [s[0] for s in order].index(key),
                           "这是%s。" % zh, "It is a %s." % en))

    # 4. Colours (age 6).
    for k, key in enumerate(ckeys):
        img = "colour-%s.png" % key
        cv = Canvas()
        cv.rect(0, 0, W, H, COLORS[key][0])
        cv.save(img)
        order = ckeys[:]
        rnd.shuffle(order)
        qs.append(question("pic-colour-%s" % key, "general", 6, 1, img,
                           "这是什么颜色？", "What colour is this?",
                           [(COLORS[o][1], COLORS[o][2]) for o in order], order.index(key),
                           "这是%s。" % COLORS[key][1], "It is %s." % COLORS[key][2]))

    path = os.path.join(ROOT, "questions", "pictures.json")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(qs, f, ensure_ascii=False, indent=1)
        f.write("\n")
    print("wrote %d picture questions and %d images" % (len(qs), len(os.listdir(OUT))))


if __name__ == "__main__":
    main()
