package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

/**
 * 位置-颜色缓冲上的线框图元：粗线、线框盒、实心小方块、方块底面参考网格。雷达与全息显示器的
 * GUI 3D 预览共用，雷达世界渲染的轴线、标记与全息底面也取自这里。全部是四边形面片——
 * 顶点格式里没有线图元可用，「粗线」是沿视线方向展开的两片正交面。
 * <p>Wireframe primitives on a position-colour buffer: thick lines, wire boxes, solid marker
 * cubes and the ground reference grid. Shared by the radar's and the monitor's GUI 3D previews;
 * the radar's world-rendered axes, markers and holo plane come from here too. Everything is a
 * quad sheet — the vertex format has no line primitive, so a "thick line" is two perpendicular
 * sheets opened along the view direction.</p>
 */
final class WireframePrimitives {

    private WireframePrimitives() {}

        static void quad(Matrix4f m, VertexConsumer vc, float x1, float y1, float z1, float x2, float y2, float z2,
                       float x3, float y3, float z3, float x4, float y4, float z4, float r, float g, float b, float a) {
            vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a);
            vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a);
            vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a);
            vc.addVertex(m, x4, y4, z4).setColor(r, g, b, a);
        }

        static void line(Matrix4f m, VertexConsumer vc, float x1, float y1, float z1, float x2, float y2, float z2,
                          float w, float r, float g, float b, float a) {
            float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 0.001f) return;
            float ux, uy, uz;
            if (Math.abs(dy / len) < 0.9f) { ux = 0; uy = 1; uz = 0; } else { ux = 1; uy = 0; uz = 0; }
            float vx = uy * dz - uz * dy, vy = uz * dx - ux * dz, vz = ux * dy - uy * dx;
            float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            vx = vx / vl * w; vy = vy / vl * w; vz = vz / vl * w;
            float wx = dy * vz - dz * vy, wy = dz * vx - dx * vz, wz = dx * vy - dy * vx;
            float wl = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
            wx = wx / wl * w; wy = wy / wl * w; wz = wz / wl * w;
            quad(m, vc, x1+vx, y1+vy, z1+vz, x2+vx, y2+vy, z2+vz, x2+wx, y2+wy, z2+wz, x1+wx, y1+wy, z1+wz, r, g, b, a);
            quad(m, vc, x1+wx, y1+wy, z1+wz, x2+wx, y2+wy, z2+wz, x2-vx, y2-vy, z2-vz, x1-vx, y1-vy, z1-vz, r, g, b, a);
            quad(m, vc, x1-vx, y1-vy, z1-vz, x2-vx, y2-vy, z2-vz, x2-wx, y2-wy, z2-wz, x1-wx, y1-wy, z1-wz, r, g, b, a);
            quad(m, vc, x1-wx, y1-wy, z1-wz, x2-wx, y2-wy, z2-wz, x2+vx, y2+vy, z2+vz, x1+vx, y1+vy, z1+vz, r, g, b, a);
        }

        static void cube(Matrix4f m, VertexConsumer vc, float cx, float cy, float cz, float s, float r, float g, float b) {
            cube(m, vc, cx, cy, cz, s, r, g, b, 0.5f);
        }

        static void cube(Matrix4f m, VertexConsumer vc, float cx, float cy, float cz, float s,
                                 float r, float g, float b, float alpha) {
            quad(m, vc, cx+s, cy-s, cz-s, cx+s, cy+s, cz-s, cx+s, cy+s, cz+s, cx+s, cy-s, cz+s, r, g, b, alpha);
            quad(m, vc, cx-s, cy-s, cz+s, cx-s, cy+s, cz+s, cx-s, cy+s, cz-s, cx-s, cy-s, cz-s, r, g, b, alpha);
            quad(m, vc, cx-s, cy+s, cz-s, cx+s, cy+s, cz-s, cx+s, cy+s, cz+s, cx-s, cy+s, cz+s, r, g, b, alpha);
            quad(m, vc, cx-s, cy-s, cz+s, cx+s, cy-s, cz+s, cx+s, cy-s, cz-s, cx-s, cy-s, cz-s, r, g, b, alpha);
            quad(m, vc, cx+s, cy-s, cz+s, cx+s, cy+s, cz+s, cx-s, cy+s, cz+s, cx-s, cy-s, cz+s, r, g, b, alpha);
            quad(m, vc, cx-s, cy-s, cz-s, cx-s, cy+s, cz-s, cx+s, cy+s, cz-s, cx+s, cy-s, cz-s, r, g, b, alpha);
        }

        static void wireframeBox(Matrix4f m, VertexConsumer vc, float cx, float cy, float cz, float s,
                                         float r, float g, float b, float a, float hw) {
            float[][] edges = {
                {cx-s,cy-s,cz-s, cx+s,cy-s,cz-s}, {cx+s,cy-s,cz-s, cx+s,cy-s,cz+s},
                {cx+s,cy-s,cz+s, cx-s,cy-s,cz+s}, {cx-s,cy-s,cz+s, cx-s,cy-s,cz-s},
                {cx-s,cy+s,cz-s, cx+s,cy+s,cz-s}, {cx+s,cy+s,cz-s, cx+s,cy+s,cz+s},
                {cx+s,cy+s,cz+s, cx-s,cy+s,cz+s}, {cx-s,cy+s,cz+s, cx-s,cy+s,cz-s},
                {cx-s,cy-s,cz-s, cx-s,cy+s,cz-s}, {cx+s,cy-s,cz-s, cx+s,cy+s,cz-s},
                {cx+s,cy-s,cz+s, cx+s,cy+s,cz+s}, {cx-s,cy-s,cz+s, cx-s,cy+s,cz+s},
            };
            for (float[] e : edges) {
                float dx = e[3]-e[0], dy = e[4]-e[1], dz = e[5]-e[2];
                float len = (float)Math.sqrt(dx*dx+dy*dy+dz*dz);
                if (len < 0.001f) continue;
                float ux, uy, uz;
                if (Math.abs(dy/len) < 0.9f) { ux=0; uy=1; uz=0; } else { ux=1; uy=0; uz=0; }
                float vx=uy*dz-uz*dy, vy=uz*dx-ux*dz, vz=ux*dy-uy*dx;
                float vl=(float)Math.sqrt(vx*vx+vy*vy+vz*vz);
                vx=vx/vl*hw; vy=vy/vl*hw; vz=vz/vl*hw;
                float wx=dy*vz-dz*vy, wy=dz*vx-dx*vz, wz=dx*vy-dy*vx;
                float wl=(float)Math.sqrt(wx*wx+wy*wy+wz*wz);
                wx=wx/wl*hw; wy=wy/wl*hw; wz=wz/wl*hw;
                quad(m, vc, e[0]+vx,e[1]+vy,e[2]+vz, e[3]+vx,e[4]+vy,e[5]+vz, e[3]+wx,e[4]+wy,e[5]+wz, e[0]+wx,e[1]+wy,e[2]+wz, r,g,b,a);
                quad(m, vc, e[0]+wx,e[1]+wy,e[2]+wz, e[3]+wx,e[4]+wy,e[5]+wz, e[3]-vx,e[4]-vy,e[5]-vz, e[0]-vx,e[1]-vy,e[2]-vz, r,g,b,a);
                quad(m, vc, e[0]-vx,e[1]-vy,e[2]-vz, e[3]-vx,e[4]-vy,e[5]-vz, e[3]-wx,e[4]-wy,e[5]-wz, e[0]-wx,e[1]-wy,e[2]-wz, r,g,b,a);
                quad(m, vc, e[0]-wx,e[1]-wy,e[2]-wz, e[3]-wx,e[4]-wy,e[5]-wz, e[3]+vx,e[4]+vy,e[5]+vz, e[0]+vx,e[1]+vy,e[2]+vz, r,g,b,a);
            }
        }

        /** 方块底面参考网格，原点两轴线略亮。
         *  Reference grid on the block's bottom face; the two origin lines are slightly brighter.
         *  @param m 变换矩阵 / transform
         *  @param vc 顶点消费者 / vertex consumer
         *  @param extent 半边长（方块）/ half size in blocks
         *  @param halfWidth 线的半宽（方块，调用方按各自的线宽口径给）/ half line width in blocks
         *                   (callers supply their own stroke policy) */
        static void referenceGrid(Matrix4f m, VertexConsumer vc, float extent, float halfWidth) {
            int steps = (int) Math.ceil(extent);
            float y = -0.52f;
            for (int i = -steps; i <= steps; i++) {
                float v = i;
                float alpha = i == 0 ? 0.30f : 0.13f;
                line(m, vc, -extent, y, v, extent, y, v, halfWidth, 0.85f, 0.82f, 0.72f, alpha);
                line(m, vc, v, y, -extent, v, y, extent, halfWidth, 0.85f, 0.82f, 0.72f, alpha);
            }
        }
}
