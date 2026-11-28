# 创造栏横幅合成器：图标 + 节点连线
# 用户的 Blockbench 像素字标题图居中作「图中的节点」，两侧用图上采样的同色系画
# 节点 + 金/蓝连线，数据脉冲沿连线流动（左入流→节点→图标；图标→右节点双线→流出边缘）。
# 图标区 89×17 几乎等比（源 5.21:1 → 5.24:1）；脉冲穿过节点体时隐藏（进出节点读感）。
# 162×18 每帧 x 12 帧，纵向拼接；mcmeta: frametime 5, height 18。
# 用法：python -I compose_banner.py <输出 banner.png 路径>
from PIL import Image
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "create-schematic-compute.png")
W, H, FRAMES = 162, 18, 12

# 采样自源图 / sampled from the source art
BLACK      = (0x00, 0x00, 0x00, 255)  # 底 / ground
GOLD       = (0xED, 0xC3, 0x43, 255)  # CREATE 主金 / letter gold
GOLD_HI    = (0xFA, 0xEF, 0x74, 255)  # 亮金 / bright gold
BLUE       = (0x4F, 0x74, 0xE5, 255)  # SCHEMATIC 主蓝 / letter blue
BLUE_HI    = (0x8F, 0xA8, 0xF2, 255)  # 亮蓝 / bright blue
NAVY       = (0x1C, 0x29, 0x51, 255)  # 竖条藏青（节点标题条）/ bar navy (node header)
NAVY_BODY  = (0x10, 0x18, 0x2E, 255)  # 节点体 / node body
BLUE_MID   = (0x33, 0x4C, 0x95, 255)  # 蓝轮廓（节点描边）/ blue mid (node border)
NAVY_LINE  = (0x0D, 0x15, 0x24, 255)  # 节点内容行 / node content lines
TRAIL_GOLD = [(0xC8, 0x9F, 0x35, 255), (0x8F, 0x73, 0x27, 255), (0x54, 0x44, 0x18, 255), (0x2A, 0x24, 0x0E, 255)]
TRAIL_BLUE = [(0x3D, 0x5A, 0xB8, 255), (0x2A, 0x3F, 0x85, 255), (0x1A, 0x2A, 0x55, 255), (0x0F, 0x18, 0x30, 255)]

# 拓扑 / topology：入流→L节点→图标；图标→R节点（金上行 + 蓝下行）→流出边缘
ART_X, ART_W, ART_H = 36, 89, 17          # 图标居中（左右各留 36/37px 连线区）/ centered art
L = dict(x0=6, y0=5, x1=24, y1=12)        # 左节点 / left node
R = dict(x0=136, y0=4, x1=154, y1=13)     # 右节点 / right node
LANES = [
    dict(y=8, start=0, end=ART_X - 1, hidden=(L["x0"], L["x1"]), wire=((0, 5, 8), (25, ART_X - 1, 8)),
         color=GOLD, pulse=GOLD_HI, trail=TRAIL_GOLD, phase=0, speed=1),
    dict(y=7, start=ART_X + ART_W, end=161, hidden=(R["x0"], R["x1"]), wire=((ART_X + ART_W, 135, 7), (155, 161, 8)),
         exit_y=8, color=GOLD, pulse=GOLD_HI, trail=TRAIL_GOLD, phase=6, speed=1),
    dict(y=11, start=ART_X + ART_W, end=135, hidden=None, wire=((ART_X + ART_W, 135, 11),),
         color=BLUE, pulse=BLUE_HI, trail=TRAIL_BLUE, phase=9, speed=2),
]
PINS = [(L["x0"], 8, GOLD_HI), (L["x1"], 8, GOLD),          # L 入/出 / L in/out
        (R["x0"], 7, GOLD_HI), (R["x0"], 11, BLUE_HI),      # R 双入 / R two ins
        (R["x1"], 8, GOLD)]                                 # R 出 / R out
ARRIVE = [(136, 11, BLUE_HI, 9)]                            # 蓝脉冲抵达 R 下入引脚点亮 / blue arrival glow


def put(px, x, y, c):
    if 0 <= x < W and 0 <= y < H:
        px[x, y] = c


def draw_node(px, n):
    x0, y0, x1, y1 = n["x0"], n["y0"], n["x1"], n["y1"]
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put(px, x, y, NAVY if y < y0 + 3 else NAVY_BODY)
    for x in range(x0, x1 + 1):
        put(px, x, y0, BLUE_MID); put(px, x, y1, BLUE_MID)
    for y in range(y0, y1 + 1):
        put(px, x0, y, BLUE_MID); put(px, x1, y, BLUE_MID)
    for dx in range(2, 7):
        put(px, x0 + dx, y0 + 1, BLUE)
    for dx in range(9, 13):
        put(px, x0 + dx, y0 + 1, BLUE)
    for dy in (y0 + 5, y1 - 2):
        if dy > y0 + 4:
            for dx in range(3, min(11, x1 - x0 - 2)):
                put(px, x0 + dx, dy, NAVY_LINE)


def draw_pulse(px, lane, t):
    y = lane["y"]
    x = lane["start"] + t * (lane["end"] - lane["start"])
    if lane["hidden"] and lane["hidden"][0] <= x <= lane["hidden"][1]:
        return  # 穿过节点体时隐藏（进出节点读感）/ hidden while crossing a node body
    if lane.get("exit_y") and lane["hidden"] and x > lane["hidden"][1]:
        y = lane["exit_y"]  # 出口段走独立 y（段内藏于节点体内的折行）/ exit segment rides its own y
    xi = int(round(x))
    for k, c in enumerate(lane["trail"]):
        tx = xi - 1 - k
        if not (lane["hidden"] and lane["hidden"][0] <= tx <= lane["hidden"][1]):
            put(px, tx, y, c)
    put(px, xi, y, lane["pulse"]); put(px, xi + 1, y, lane["pulse"])
    put(px, xi, y - 1, (lane["pulse"][0], lane["pulse"][1], lane["pulse"][2], 140))
    put(px, xi, y + 1, (lane["pulse"][0], lane["pulse"][1], lane["pulse"][2], 140))


# —— 静态底层：黑底 + 图标 + 连线段 + 节点 + 引脚 / static base: ground + art + wires + nodes + pins
base = Image.new("RGBA", (W, H), BLACK)
bp = base.load()
src = Image.open(SRC).convert("RGBA")
flat = Image.new("RGBA", src.size, BLACK)
flat.alpha_composite(src)
base.paste(flat.resize((ART_W, ART_H), Image.NEAREST), (ART_X, 0))
for lane in LANES:
    for a, b, y in lane["wire"]:
        for x in range(a, b + 1):
            put(bp, x, y, lane["color"])
draw_node(bp, L); draw_node(bp, R)
for x, y, c in PINS:
    put(bp, x, y, c)

frames = []
for f in range(FRAMES):
    im = base.copy()
    px = im.load()
    for lane in LANES:
        t = ((f + lane["phase"]) * lane["speed"]) % FRAMES / FRAMES
        draw_pulse(px, lane, t)
    for x, y, c, phase in ARRIVE:
        if (f + phase) % FRAMES >= FRAMES - 1:
            px[x, y] = c
    frames.append(im)

strip = Image.new("RGBA", (W, H * FRAMES))
for i, im in enumerate(frames):
    strip.paste(im, (0, i * H))

out = sys.argv[1]
os.makedirs(os.path.dirname(out), exist_ok=True)
strip.save(out)
with open(out + ".mcmeta", "w", newline="\n") as fh:
    json.dump({"animation": {"frametime": 5, "height": 18}}, fh, indent=2)
    fh.write("\n")
strip.resize((W * 5, H * FRAMES * 5), Image.NEAREST).save(
    os.path.join(HERE, "preview.png"))
print("frames:", FRAMES, "size:", strip.size, "(animated, mcmeta written)")
