# 创造栏横幅生成器 v2：节点图传输数据
# 用 EditorTheme 默认主题配色画三个节点 + 标量/音频连线，数据脉冲沿连线流动；
# 左缘入流、右缘出流贯穿全宽。162x18 每帧 x 12 帧，纵向拼接；mcmeta: frametime 5, height 18。
# 用法：python -I gen_banner.py <输出 banner.png 路径>
from PIL import Image
import json
import os
import sys

W, H, FRAMES = 162, 18, 12

# EditorTheme DEFAULT_COLORS（主题 1 默认暖色）/ editor default theme palette
BG         = (0x1F, 0x1E, 0x1A, 255)  # bg 画布
GRID       = (0x2C, 0x2A, 0x24, 255)  # grid 网格点
NODE       = (0x3A, 0x38, 0x32, 255)  # node 节点体
HEADER     = (0x4A, 0x3F, 0x28, 255)  # header 节点标题条
BORDER     = (0x5A, 0x4D, 0x3A, 255)  # border 节点描边
EDGE       = (0x14, 0x13, 0x10, 255)  # 横幅外框（比 bg 再暗一档）/ banner frame
WIRE_SC    = (0xC5, 0x96, 0x2B, 255)  # wire 标量连线（金）
WIRE_AU    = (0x3F, 0xB8, 0xA8, 255)  # wire_audio 音频连线（青）
PIN_IN     = (0xD4, 0xA0, 0x17, 255)  # input 标量入引脚
PIN_OUT    = (0xB8, 0x73, 0x33, 255)  # output 标量出引脚
PIN_AU     = (0x5E, 0xD0, 0xBC, 255)  # pin_audio 音频引脚
DASH       = (0x7A, 0x68, 0x48, 255)  # 标题条上的“文字”短划 / header text dashes
LINE       = (0x2C, 0x2A, 0x24, 255)  # 节点体内的“内容行” / content lines in body
PULSE_SC   = (0xFF, 0xAA, 0x00, 255)  # 标量数据脉冲（亮琥珀）/ scalar data pulse
PULSE_AU   = (0x7F, 0xF0, 0xDC, 255)  # 音频数据脉冲（亮青）/ audio data pulse
TRAIL_SC   = [(0xC8, 0x96, 0x2B, 255), (0x8A, 0x6E, 0x24, 255), (0x54, 0x42, 0x18, 255), (0x2E, 0x26, 0x10, 255)]
TRAIL_AU   = [(0x3F, 0xB8, 0xA8, 255), (0x2A, 0x7C, 0x70, 255), (0x1B, 0x50, 0x48, 255), (0x10, 0x30, 0x2A, 255)]


def put(px, x, y, c):
    if 0 < x < W - 1 and 0 < y < H - 1:
        px[x, y] = c


def qbez(p0, ctrl, p1, t):
    u = 1 - t
    return (u * u * p0[0] + 2 * u * t * ctrl[0] + t * t * p1[0],
            u * u * p0[1] + 2 * u * t * ctrl[1] + t * t * p1[1])


def draw_node(px, x0, y0, x1, y1, header_rows=3):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put(px, x, y, HEADER if y < y0 + header_rows else NODE)
    for x in range(x0, x1 + 1):
        put(px, x, y0, BORDER); put(px, x, y1, BORDER)
    for y in range(y0, y1 + 1):
        put(px, x0, y, BORDER); put(px, x1, y, BORDER)
    # 标题短划 + 内容行 / header dashes + body content lines
    for dx in range(2, 8):
        put(px, x0 + dx, y0 + 1, DASH)
    for dx in range(10, min(15, x1 - x0 - 2)):
        put(px, x0 + dx, y0 + 1, DASH)
    for dy in (y0 + header_rows + 2, y1 - 2):
        for dx in range(3, min(13, x1 - x0 - 3)):
            put(px, x0 + dx, dy, LINE)


def draw_wire(px, p0, ctrl, p1, color):
    for i in range(49):
        x, y = qbez(p0, ctrl, p1, i / 48)
        put(px, int(round(x)), int(round(y)), color)


def draw_pulse(px, wire, t, head, trail):
    p0, ctrl, p1 = wire
    # 头部 2px + 渐隐尾迹 / 2px head + fading trail
    for k, c in enumerate(trail):
        x, y = qbez(p0, ctrl, p1, max(0.0, t - 0.028 * (k + 1)))
        put(px, int(round(x)), int(round(y)), c)
    x, y = qbez(p0, ctrl, p1, t)
    xi, yi = int(round(x)), int(round(y))
    put(px, xi, yi, head)
    put(px, xi + 1, yi, head)
    put(px, xi, yi - 1, (head[0], head[1], head[2], 140))
    put(px, xi, yi + 1, (head[0], head[1], head[2], 140))


# 拓扑：入流 → A ──标量──> B ──标量──> C → 出流，A ──音频──> B；
# 五根连线相位错开，任一时刻全幅都有数据在流动。
# Topology: inflow → A → scalar → B → scalar → C → outflow, plus an audio run;
# five wires with staggered phases keep data moving across the full width.
NODES = [(10, 4, 34, 14), (62, 4, 86, 14), (114, 4, 138, 14)]
W0 = ((1, 9), (5, 9), (9, 9))         # 入流 → A.in（缘外进入）/ inflow from off-edge
W1 = ((36, 8), (49, 10), (61, 8))     # A.out 标量 → B.in
W2 = ((36, 12), (49, 14), (61, 12))   # A.out 音频 → B.in
W3 = ((88, 9), (101, 13), (113, 7))   # B.out 标量 → C.in（上行）
W4 = ((140, 9), (150, 9), (160, 9))   # C.out → 出流（流出画外）/ outflow off-edge
WIRES = [
    (W0, WIRE_SC, PULSE_SC, TRAIL_SC, 2),
    (W1, WIRE_SC, PULSE_SC, TRAIL_SC, 0),
    (W2, WIRE_AU, PULSE_AU, TRAIL_AU, 5),
    (W3, WIRE_SC, PULSE_SC, TRAIL_SC, 8),
    (W4, WIRE_SC, PULSE_SC, TRAIL_SC, 10),
]
# 入引脚点亮位（脉冲抵达处）/ destination pins that light up on arrival
ARRIVE = [(W0, 2, PULSE_SC, 10, 9), (W1, 0, PULSE_SC, 62, 8), (W2, 5, PULSE_AU, 62, 12), (W3, 8, PULSE_SC, 114, 7)]

frames = []
for f in range(FRAMES):
    im = Image.new("RGBA", (W, H), BG)
    px = im.load()
    for x in range(W):
        px[x, 0] = EDGE; px[x, H - 1] = EDGE
    for y in range(H):
        px[0, y] = EDGE; px[W - 1, y] = EDGE
    for gx in range(8, W - 6, 12):
        px[gx, 1] = GRID; px[gx, 16] = GRID
    for n in NODES:
        draw_node(px, *n)
    for wire, wc, *_ in WIRES:
        draw_wire(px, *wire, wc)
    # 引脚（出=铜/音频青，入=金/音频青）/ pins (out copper/audio-teal, in gold/audio-teal)
    put(px, 10, 9, PIN_IN)
    put(px, 35, 8, PIN_OUT); put(px, 62, 8, PIN_IN)
    put(px, 35, 12, PIN_AU); put(px, 62, 12, PIN_AU)
    put(px, 87, 9, PIN_OUT); put(px, 114, 7, PIN_IN)
    put(px, 139, 9, PIN_OUT)
    # 脉冲相位错开，任一时刻都有数据在流动 / staggered phases
    for wire, wc, head, trail, phase in WIRES:
        draw_pulse(px, wire, ((f + phase) % FRAMES) / FRAMES, head, trail)
    # 脉冲抵达时入引脚点亮 / the input pin lights up on arrival
    for _, phase, head, ax, ay in ARRIVE:
        if (f + phase) % FRAMES >= FRAMES - 1:
            px[ax, ay] = head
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
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "preview.png"))
print("frames:", FRAMES, "size:", strip.size)
