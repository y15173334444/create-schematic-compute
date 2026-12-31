package io.github.y15173334444.create_schematic_compute.client.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/** 离线正交光栅器。共享游戏烘好的角点和法线，深度越大越靠前。
 *  Offline orthographic rasterizer. Use the game's baked corners and normals. Larger Z is closer. */
final class DragonRaster {
    // 北、东、南、西、上、下，每面从左上角顺时针排列。 / N,E,S,W,top,bottom in clockwise UV order.
    private static final int[][] FACES = {
            {3, 2, 0, 1}, {7, 3, 1, 5}, {6, 7, 5, 4}, {2, 6, 4, 0}, {2, 3, 7, 6}, {4, 5, 1, 0}
    };
    private final Matrix4f[] bones;
    private final Vector3f[] corners = new Vector3f[8];
    private final Vector3f normal = new Vector3f();
    private final int[] texture;
    private final int stride;
    private final int rows;
    private float[] depth;
    private int[] pixels;
    private int width, height;

    DragonRaster(StarryNightSampler sampler, BufferedImage atlas) {
        bones = new Matrix4f[sampler.boneCount()];
        Arrays.setAll(bones, i -> new Matrix4f());
        Arrays.setAll(corners, i -> new Vector3f());
        stride = atlas.getWidth();
        rows = atlas.getHeight();
        texture = atlas.getRGB(0, 0, stride, rows, null, 0, stride);
    }

    void render(BufferedImage target, StarryNightSampler sampler, Matrix4f view, float x, float y, float scale) {
        width = target.getWidth();
        height = target.getHeight();
        pixels = ((DataBufferInt) target.getRaster().getDataBuffer()).getData();
        if (depth == null || depth.length != pixels.length) depth = new float[pixels.length];
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        for (int i = 0; i < bones.length; i++) sampler.transform(i, bones[i]).mulLocal(view);

        for (var cube : sampler.cubes()) {
            var bone = bones[cube.bone()];
            for (int i = 0; i < 8; i++) {
                var p = bone.transformPosition(cube.corners()[i], corners[i]);
                p.x = x + p.x * scale - .5f;
                p.y = y - p.y * scale - .5f;
            }
            for (int i = 0; i < 6; i++) {
                bone.transformDirection(cube.normals()[i], normal);
                if (normal.z <= 0) continue;
                int[] f = FACES[i];
                face(corners[f[0]], corners[f[1]], corners[f[2]], corners[f[3]], cube.uv(), 4 * i);
            }
        }
    }

    // 正交投影保留平行四边形。每行先求 UV 落在面内的区间，再插值深度和纹理，细长飞羽也无需遍历整个包围盒。
    // Projected quads stay affine. Clip each scanline in UV space before shading even the narrowest feathers.
    private void face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, float[] uv, int i) {
        float minX = Math.min(Math.min(a.x, b.x), Math.min(c.x, d.x));
        float maxX = Math.max(Math.max(a.x, b.x), Math.max(c.x, d.x));
        if (maxX < 0 || minX >= width) return;
        int top = Math.max(0, (int) Math.ceil(Math.min(Math.min(a.y, b.y), Math.min(c.y, d.y))));
        int bottom = Math.min(height - 1, (int) Math.floor(Math.max(Math.max(a.y, b.y), Math.max(c.y, d.y))));
        if (bottom < top) return;

        float bx = b.x - a.x, by = b.y - a.y, dx = d.x - a.x, dy = d.y - a.y;
        float det = bx * dy - dx * by;
        if (Math.abs(det) < 1e-5f) return;
        float ux = dy / det, uy = -dx / det, vx = -by / det, vy = bx / det;
        float du = ux == 0 ? 0 : 1 / ux, dv = vx == 0 ? 0 : 1 / vx;
        float dzU = b.z - a.z, dzV = d.z - a.z;
        int x0 = Math.round(uv[i] * stride), y0 = Math.round(uv[i + 1] * rows);
        int tw = Math.round(uv[i + 2] * stride) - x0, th = Math.round(uv[i + 3] * rows) - y0;
        // 左上方主光和右侧冷轮廓光。 / Soft upper-left key and a cool rim from the right.
        float light = Math.max(0, -.47f * normal.x + .68f * normal.y + .56f * normal.z);
        float rim = Math.max(0, .76f * normal.x + .5f * normal.y - .42f * normal.z);
        int red = (int) (160 + 96 * light + 40 * rim);
        int green = (int) (177 + 79 * light + 64 * rim);
        int blue = (int) (201 + 55 * light + 82 * rim);
        for (int y = top; y <= bottom; y++) {
            float u = (y - a.y) * uy, v = (y - a.y) * vy;
            float left = Math.max(0, minX), right = Math.min(width - 1, maxX);
            if (ux == 0) {
                if (u < 0 || u > 1) continue;
            } else {
                left = Math.max(left, a.x + ((du > 0 ? 0 : 1) - u) * du);
                right = Math.min(right, a.x + ((du > 0 ? 1 : 0) - u) * du);
            }
            if (vx == 0) {
                if (v < 0 || v > 1) continue;
            } else {
                left = Math.max(left, a.x + ((dv > 0 ? 0 : 1) - v) * dv);
                right = Math.min(right, a.x + ((dv > 0 ? 1 : 0) - v) * dv);
            }
            int start = (int) Math.ceil(left);
            if (start > right) continue;
            int end = (int) right;
            int pos = y * width + start;
            for (int x = start; x <= end; x++, pos++) {
                float fu = u + (x - a.x) * ux, fv = v + (x - a.x) * vx;
                float z = a.z + fu * dzU + fv * dzV;
                if (z <= depth[pos]) continue;
                int tx = x0 + Math.clamp((int) (fu * tw), 0, tw - 1);
                int ty = y0 + Math.clamp((int) (fv * th), 0, th - 1);
                int rgb = texture[ty * stride + tx];
                if ((rgb >>> 24) < 128) continue;
                depth[pos] = z;
                int r = Math.min(255, (rgb >>> 16 & 255) * red >> 8);
                int g = Math.min(255, (rgb >>> 8 & 255) * green >> 8);
                int b1 = Math.min(255, (rgb & 255) * blue >> 8);
                pixels[pos] = (r << 16) | (g << 8) | b1;
            }
        }
    }
}
