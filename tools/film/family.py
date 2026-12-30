"""People of the film: the bodies of the game (tools/sprites/figures.py) with heads that can be looked at."""
import face
import frame  # noqa: F401, it knows where the models are
import figures
from iso3d import S, T

# Colors as in models.HUMAN_COLORS.
CLOTHES = {
    "father": dict(skin=(196, 146, 116), boots=(62, 48, 38), pants=(58, 66, 84), shirt=(70, 92, 82), sleeve=(70, 92, 82), belt=(52, 42, 34), hat=None),
    "mother": dict(skin=(212, 164, 136), boots=(74, 56, 46), pants=(72, 70, 78), shirt=(150, 72, 60), sleeve=(150, 72, 60), belt=(52, 42, 34), hat=None),
    "daughter": dict(skin=(216, 168, 140), boots=(150, 70, 78), pants=(66, 78, 104), shirt=(186, 146, 62), sleeve=(186, 146, 62), belt=(52, 42, 34), hat=None),
    "son": dict(skin=(208, 158, 128), boots=(70, 72, 76), pants=(98, 82, 62), shirt=(70, 112, 134), sleeve=(70, 112, 134), belt=(52, 42, 34), hat=None),
}
SIZE = {"father": 1.0, "mother": 0.93, "daughter": 0.70, "son": 0.60}
# The head of a child does not shrink as much as its body.
HEAD = {"father": 1.0, "mother": 1.0, "daughter": 1.22, "son": 1.36}


def somebody(sc, who, pose, feel, gaze=(0, 0), blink=0.0, detail=1.0):
    """One of the family. [pose] as in gait.py, plus the angles of the arms. The origin is between the feet, for somebody who sits at the hips."""
    look = face.head(who, feel, gaze, blink, detail)

    def head(s):
        with s.push(S(HEAD[who])):
            look(s)
    with sc.push(S(SIZE[who])):
        figures.person(sc, who, dict(dict(fingers=0.35), **pose, head=head), CLOTHES[who], False)


def soldier(sc, who, pose, feel, gaze=(0, 0), blink=0.0, detail=1.0):
    """[who]: soldier_a to soldier_c."""
    import models
    with sc.push(S(1.0)):
        figures.person(sc, "soldier", dict(dict(fingers=0.8 if pose.get("weapon") else 0.3), **pose, head=face.head(who, feel, gaze, blink, detail)), dict(models.HUMAN_COLORS["soldier"], skin=face.PEOPLE[who]["skin"]), True)
