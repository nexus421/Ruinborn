"""Pictures with a palette look like before (E-146): no invented colors and no holes in a roof. Run it with: python3 -m unittest discover tools/sprites"""
import unittest

import numpy as np
from PIL import Image

from generate import _mend

ROOF, PINK, FAINT, EDGE = (80, 84, 88, 255), (230, 60, 200, 255), (255, 255, 255, 12), (90, 94, 98, 20)


def small(picture, palette, index):
    """[picture] as RGBA rows and what the quantizer made of it."""
    im = Image.fromarray(np.array(picture, np.uint8), "RGBA")
    p = Image.fromarray(np.array(index, np.uint8), "P")
    p.putpalette(sum(palette, ()), "RGBA")
    return p, im


def result(p):
    return np.asarray(p.convert("RGBA")).astype(int)


class SmallTest(unittest.TestCase):
    def test_an_invented_color_becomes_what_it_stands_for(self):
        p, im = small([[ROOF] * 8] * 4, [ROOF, PINK], [[0, 1] * 4] * 4)
        _mend(p, im)
        self.assertLess(np.abs(result(p) - ROOF).max(), 3)

    def test_a_roof_has_no_holes(self):
        p, im = small([[ROOF] * 8] * 4, [ROOF, FAINT], [[0, 0, 0, 1] * 2] * 4)
        _mend(p, im)
        self.assertLess(np.abs(result(p) - ROOF).max(), 3)

    def test_a_soft_edge_stays_soft_while_the_holes_beside_it_are_closed(self):
        row = [ROOF] * 6 + [EDGE] * 2
        p, im = small([row] * 4, [ROOF, EDGE], [[0, 1, 0, 0, 1, 0, 1, 1]] * 4)
        _mend(p, im)
        self.assertLess(np.abs(result(p)[:, :6] - ROOF).max(), 3)
        self.assertLess(np.abs(result(p)[:, 6:] - EDGE).max(), 3)

    def test_a_good_palette_stays_as_it_is(self):
        p, im = small([[ROOF, EDGE] * 4] * 4, [ROOF, EDGE], [[0, 1] * 4] * 4)
        _mend(p, im)
        self.assertEqual(0, np.abs(result(p) - np.asarray(im)).max())


if __name__ == "__main__":
    unittest.main()
