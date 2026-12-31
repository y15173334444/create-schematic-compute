import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;

/** 生成冰羽图标的各档分辨率，仅打包时运行。 / Render an ice feather at all macOS icon sizes at build time. */
class AppIcon {
    public static void main(String[] args) throws Exception {
        for (int size : new int[]{16, 32, 128, 256, 512}) {
            for (int scale : new int[]{1, 2}) {
                int pixels = size * scale;
                var icon = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
                var g = icon.createGraphics();
                g.scale(pixels / 1024d, pixels / 1024d);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                draw(g);
                g.dispose();
                String suffix = scale == 1 ? ".png" : "@2x.png";
                ImageIO.write(icon, "png", new File(args[0], "icon_" + size + "x" + size + suffix));
            }
        }
    }

    private static void draw(Graphics2D g) {
        g.setPaint(new GradientPaint(300, 100, new Color(0x2867ac), 670, 880, new Color(0x101941)));
        g.fillRoundRect(98, 98, 828, 828, 366, 366);
        g.setColor(new Color(255, 255, 255, 50));
        g.setStroke(new BasicStroke(6));
        g.drawRoundRect(102, 102, 820, 820, 358, 358);

        // 中轴两侧各留一条羽隙，小尺寸下仍能看出剪影。 / Keep the notches legible at small sizes.
        var feather = new Path2D.Float();
        feather.moveTo(775, 212);
        feather.curveTo(608, 282, 445, 289, 395, 484);
        feather.lineTo(480, 426);
        feather.curveTo(398, 505, 343, 525, 337, 661);
        feather.curveTo(453, 530, 607, 460, 775, 212);
        g.setPaint(new GradientPaint(410, 664, new Color(0x6bdafb), 645, 260, Color.WHITE));
        g.fill(feather);
        feather.reset();
        feather.moveTo(775, 212);
        feather.curveTo(764, 412, 710, 500, 560, 549);
        feather.lineTo(687, 536);
        feather.curveTo(587, 662, 479, 665, 371, 680);
        feather.curveTo(491, 535, 668, 426, 775, 212);
        g.setPaint(new GradientPaint(500, 640, new Color(0x379df6), 770, 275, new Color(0xa6fffa)));
        g.fill(feather);
        feather.reset();
        feather.moveTo(227, 785);
        feather.curveTo(382, 536, 628, 464, 775, 212);
        feather.curveTo(634, 497, 432, 543, 257, 809);
        g.setColor(Color.WHITE);
        g.fill(feather);
        star(g, 313, 333, 85);
        star(g, 723, 695, 62);
        star(g, 778, 602, 24);
    }

    private static void star(Graphics2D g, int x, int y, int size) {
        var spark = new Path2D.Float();
        spark.moveTo(x, y - size);
        spark.quadTo(x, y, x + size, y);
        spark.quadTo(x, y, x, y + size);
        spark.quadTo(x, y, x - size, y);
        spark.quadTo(x, y, x, y - size);
        g.fill(spark);
    }
}
