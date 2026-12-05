package dev.nightclient.platform;
import dev.nightclient.renderer.WorldRibbon;
import net.minecraft.gizmos.Gizmo;
import net.minecraft.gizmos.GizmoPrimitives;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class HitboxRibbonGizmo implements Gizmo {
    private static final boolean BACKFACE_CULLED = detectBackfaceCulled();
    private static final QuadSink SINK = new QuadSink();

    private static boolean detectBackfaceCulled() {
        try {
            return net.minecraft.client.renderer.RenderPipelines.DEBUG_FILLED_BOX.isCull();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static final class QuadSink implements WorldRibbon.Quads {
        GizmoPrimitives out;
        float opacity;
        boolean fullOpacity;
        boolean doubleSided;

        @Override
        public void quad(double ax, double ay, double az, double bx, double by, double bz,
                         double cx, double cy, double cz, double dx, double dy, double dz, int color) {
            int argb;
            if (fullOpacity) {
                if ((color >>> 24) == 0) return;
                argb = color;
            } else {
                int alpha = Math.max(0, Math.min(255, Math.round((color >>> 24) * opacity)));
                if (alpha == 0) return;
                argb = (alpha << 24) | (color & 0xffffff);
            }
            Vec3 va = new Vec3(ax, ay, az);
            Vec3 vb = new Vec3(bx, by, bz);
            Vec3 vc = new Vec3(cx, cy, cz);
            Vec3 vd = new Vec3(dx, dy, dz);
            out.addQuad(va, vb, vc, vd, argb);
            if (doubleSided) {
                out.addQuad(va, vd, vc, vb, argb);
            }
        }
    }

    private final AABB box;
    private final WorldRibbon.View view;
    private final boolean stroke;
    private final int color,fill;
    private final float width;
    private final Vec3 eye,end;
    public HitboxRibbonGizmo(AABB box,WorldRibbon.View view,boolean stroke,int color,int fill,float width,Vec3 eye,Vec3 end){this.box=box;this.view=view;this.stroke=stroke;this.color=color;this.fill=fill;this.width=width;this.eye=eye;this.end=end;}

    private static boolean isBoxVisible(WorldRibbon.View view, AABB box, Vec3 eye, Vec3 end, float width) {
        return WorldFeatureBridge.isBoxVisible(view, box, eye, end, width);
    }

    @Override public void emit(final GizmoPrimitives out,final float opacity){
        if(out==null||opacity<=0.0f)return;
        final GizmoPrimitives prevOut=SINK.out;
        final float prevOpacity=SINK.opacity;
        final boolean prevFull=SINK.fullOpacity;
        final boolean prevDouble=SINK.doubleSided;
        SINK.out=out;
        SINK.opacity=opacity;
        SINK.fullOpacity=opacity>=1.0f;
        try{
            boolean drawFill=(fill>>>24)!=0;
            boolean drawStroke=stroke&&(color>>>24)!=0;
            if((!drawFill&&!drawStroke)||box==null)return;
            if(view!=null&&!isBoxVisible(view,box,drawStroke?eye:null,drawStroke?end:null,width))return;
            if(drawFill){
                SINK.doubleSided=BACKFACE_CULLED;
                WorldFeatureBridge.drawBox(SINK,view,box,false,0,fill,width);
            }
            if(drawStroke){
                SINK.doubleSided=false;
                WorldFeatureBridge.drawBox(SINK,view,box,true,color,0,width);
                if(eye!=null&&end!=null)WorldRibbon.line(SINK,view,eye.x,eye.y,eye.z,end.x,end.y,end.z,width,color);
            }
        }finally{
            SINK.out=prevOut;
            SINK.opacity=prevOpacity;
            SINK.fullOpacity=prevFull;
            SINK.doubleSided=prevDouble;
        }
    }
}
