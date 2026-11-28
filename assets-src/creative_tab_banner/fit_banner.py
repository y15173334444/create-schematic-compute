# 把 Blockbench 绘制的标题源图适配成创造栏横幅（162×18，静态单帧）。
# 源图 1042×200（5.21:1）→ 162×18（9:1）：整幅 NEAREST 压扁——源图是像素字，硬边保真；
# 源图的“黑底”其实是透明（17% 全透明像素），横幅必须不透明（否则漏出创造栏灰网格），
# 统一垫黑底，与显示观感一致。
# 用法：python -I fit_banner.py <输出 banner.png 路径>
from PIL import Image
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "create-schematic-compute.png")
W, H = 162, 18

src = Image.open(SRC).convert("RGBA")
flat = Image.new("RGBA", src.size, (0, 0, 0, 255))
flat.alpha_composite(src)
banner = flat.resize((W, H), Image.NEAREST)

out = sys.argv[1]
os.makedirs(os.path.dirname(out), exist_ok=True)
banner.save(out)
# 静态贴图：无 mcmeta（若存在旧动画 mcmeta 一并清理）/ static sprite: no mcmeta
old_meta = out + ".mcmeta"
if os.path.exists(old_meta):
    os.remove(old_meta)
print("banner:", banner.size, "static (mcmeta removed if any)")
