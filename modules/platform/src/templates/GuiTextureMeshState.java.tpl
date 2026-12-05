package dev.nightclient.platform;

import com.mojang.blaze3d.vertex.VertexConsumer;
import @@PIPELINE_PACKAGE@@.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;
import @@GUI_STATE_PACKAGE@@.GuiElementRenderState;

public final class GuiTextureMeshState implements GuiElementRenderState {
    @@ROUNDED_PIPELINE@@
    public static void prewarm(){@@ROUNDED_PREWARM@@}
    private final float[] v;
    private final int[] packed;
    private final boolean analytic;
    private final boolean quads;
    private final ScreenRectangle bounds,scissor;
    private final TextureSetup textures;
    public GuiTextureMeshState(int[] packedQuads,float minX,float minY,float maxX,float maxY,Matrix3x2f pose,float[] clip,TextureSetup textures,int screenWidth,int screenHeight){
        this.v=null;this.packed=packedQuads;this.analytic=false;this.quads=true;this.textures=textures;
        boolean identity=pose.m00()==1f && pose.m01()==0f && pose.m10()==0f && pose.m11()==1f && pose.m20()==0f && pose.m21()==0f;
        float left=minX,top=minY,right=maxX,bottom=maxY;
        if(!identity){
            left=Float.POSITIVE_INFINITY;top=left;right=Float.NEGATIVE_INFINITY;bottom=right;
            float m00=pose.m00(),m10=pose.m10(),m20=pose.m20(),m01=pose.m01(),m11=pose.m11(),m21=pose.m21();
            for(int i=0;i<packedQuads.length;i+=6){
                float x=Float.intBitsToFloat(packedQuads[i]),y=Float.intBitsToFloat(packedQuads[i+1]);
                float tx=m00*x+m10*y+m20,ty=m01*x+m11*y+m21;
                packedQuads[i]=Float.floatToRawIntBits(tx);
                packedQuads[i+1]=Float.floatToRawIntBits(ty);
                if(tx<left)left=tx;if(tx>right)right=tx;if(ty<top)top=ty;if(ty>bottom)bottom=ty;
            }
        }
        int gl=(int)Math.floor(left),gt=(int)Math.floor(top),gr=(int)Math.ceil(right),gb=(int)Math.ceil(bottom);
        ScreenRectangle geometryBounds=new ScreenRectangle(gl,gt,Math.max(1,gr-gl),Math.max(1,gb-gt));
        ScreenRectangle rawScissor=GuiMeshState.scissor(pose,clip,screenWidth,screenHeight);
        if(rawScissor!=null && gl>=rawScissor.left() && gt>=rawScissor.top() && gr<=rawScissor.right() && gb<=rawScissor.bottom()){
            scissor=null;
            bounds=geometryBounds.intersection(new ScreenRectangle(0,0,Math.max(1,screenWidth),Math.max(1,screenHeight)));
        }else{
            scissor=rawScissor;
            ScreenRectangle effectiveClip=scissor==null?new ScreenRectangle(0,0,Math.max(1,screenWidth),Math.max(1,screenHeight)):scissor;
            bounds=geometryBounds.intersection(effectiveClip);
        }
    }
    public GuiTextureMeshState(float[] vertices,Matrix3x2f pose,float[] clip,TextureSetup textures,int screenWidth,int screenHeight,boolean backdrop,boolean topDown){
        this(vertices,pose,clip,textures,screenWidth,screenHeight,backdrop,topDown,false,false);
    }
    public GuiTextureMeshState(float[] vertices,Matrix3x2f pose,float[] clip,TextureSetup textures,int screenWidth,int screenHeight,boolean backdrop,boolean topDown,boolean analytic){
        this(vertices,pose,clip,textures,screenWidth,screenHeight,backdrop,topDown,analytic,false);
    }
    public GuiTextureMeshState(float[] vertices,Matrix3x2f pose,float[] clip,TextureSetup textures,int screenWidth,int screenHeight,boolean backdrop,boolean topDown,boolean analytic,boolean quads){
        this.packed=null;this.analytic=analytic;this.quads=quads && (vertices.length % 48 == 0);this.v=vertices;this.textures=textures;float left=Float.POSITIVE_INFINITY,top=left,right=Float.NEGATIVE_INFINITY,bottom=right;
        boolean identity=pose.m00()==1f && pose.m01()==0f && pose.m10()==0f && pose.m11()==1f && pose.m20()==0f && pose.m21()==0f;
        if(identity && !backdrop){
            if(this.quads){
                for(int i=0;i<v.length;i+=48){
                    float x0=v[i],y0=v[i+1],x1=v[i+8],y1=v[i+9],x2=v[i+16],y2=v[i+17],x3=v[i+40],y3=v[i+41];
                    if(x0<left)left=x0;if(x0>right)right=x0;if(y0<top)top=y0;if(y0>bottom)bottom=y0;
                    if(x1<left)left=x1;if(x1>right)right=x1;if(y1<top)top=y1;if(y1>bottom)bottom=y1;
                    if(x2<left)left=x2;if(x2>right)right=x2;if(y2<top)top=y2;if(y2>bottom)bottom=y2;
                    if(x3<left)left=x3;if(x3>right)right=x3;if(y3<top)top=y3;if(y3>bottom)bottom=y3;
                }
            }else{
                for(int i=0;i<v.length;i+=8){float x=v[i],y=v[i+1];if(x<left)left=x;if(x>right)right=x;if(y<top)top=y;if(y>bottom)bottom=y;}
            }
        }else{
            float m00=pose.m00(),m10=pose.m10(),m20=pose.m20(),m01=pose.m01(),m11=pose.m11(),m21=pose.m21();
            float invW=backdrop?1f/Math.max(1,screenWidth):0f,invH=backdrop?1f/Math.max(1,screenHeight):0f;
            for(int i=0;i<v.length;i+=8){float x=v[i],y=v[i+1],tx=identity?x:m00*x+m10*y+m20,ty=identity?y:m01*x+m11*y+m21;v[i]=tx;v[i+1]=ty;if(backdrop){v[i+2]=tx*invW;v[i+3]=topDown?ty*invH:1f-ty*invH;}if(tx<left)left=tx;if(tx>right)right=tx;if(ty<top)top=ty;if(ty>bottom)bottom=ty;}
        }
        int gl=(int)Math.floor(left),gt=(int)Math.floor(top),gr=(int)Math.ceil(right),gb=(int)Math.ceil(bottom);
        ScreenRectangle geometryBounds=new ScreenRectangle(gl,gt,Math.max(1,gr-gl),Math.max(1,gb-gt));
        ScreenRectangle rawScissor=GuiMeshState.scissor(pose,clip,screenWidth,screenHeight);
        if(rawScissor!=null && gl>=rawScissor.left() && gt>=rawScissor.top() && gr<=rawScissor.right() && gb<=rawScissor.bottom()){
            scissor=null;
            bounds=geometryBounds.intersection(new ScreenRectangle(0,0,Math.max(1,screenWidth),Math.max(1,screenHeight)));
        }else{
            scissor=rawScissor;
            ScreenRectangle effectiveClip=scissor==null?new ScreenRectangle(0,0,Math.max(1,screenWidth),Math.max(1,screenHeight)):scissor;
            bounds=geometryBounds.intersection(effectiveClip);
        }
    }
    public boolean visible(){return bounds!=null && GuiMeshState.visible(bounds) && GuiMeshState.visible(scissor);}
    @Override public RenderPipeline pipeline(){return analytic?ROUNDED:RenderPipelines.GUI_TEXTURED;}
    @Override public TextureSetup textureSetup(){return textures;}
    @Override public ScreenRectangle scissorArea(){return scissor;}
    @Override public ScreenRectangle bounds(){return bounds;}
    private void put(VertexConsumer out,int index,float z){out.addVertex(v[index],v[index+1],z).setUv(v[index+2],v[index+3]).setColor(v[index+4],v[index+5],v[index+6],v[index+7]);}
    private static void putPacked(VertexConsumer out,int[] p,int i,float z){
        int abgr=p[i+5];
        out.addVertex(Float.intBitsToFloat(p[i]),Float.intBitsToFloat(p[i+1]),z)
            .setUv(Float.intBitsToFloat(p[i+3]),Float.intBitsToFloat(p[i+4]))
            .setColor(abgr&255,(abgr>>>8)&255,(abgr>>>16)&255,(abgr>>>24)&255);
    }
    @Override public void buildVertices(VertexConsumer out@@BUILD_DEPTH_ARGUMENT@@){
        if(packed!=null){
            if(packed.length>=24 && out instanceof FastEntityVertexWriter fast
                && fast.nightclient$emitGuiPackedQuads(packed,@@BUILD_DEPTH@@))return;
            for(int i=0;i<packed.length;i+=6)putPacked(out,packed,i,@@BUILD_DEPTH@@);
            return;
        }
        if(v.length>=48 && out instanceof FastEntityVertexWriter fast
            && fast.nightclient$emitGuiTexturedQuads(v,@@BUILD_DEPTH@@,analytic,quads))return;
        if(quads){
            for(int i=0;i<v.length;i+=48){
                put(out,i,@@BUILD_DEPTH@@);
                put(out,i+40,@@BUILD_DEPTH@@);
                put(out,i+16,@@BUILD_DEPTH@@);
                put(out,i+8,@@BUILD_DEPTH@@);
            }
            return;
        }
        for(int i=0;i<v.length;i+=24){
            put(out,i,@@BUILD_DEPTH@@);
            if(analytic && v[i+3]>15f){
                put(out,i+40,@@BUILD_DEPTH@@);
                put(out,i+16,@@BUILD_DEPTH@@);
                put(out,i+8,@@BUILD_DEPTH@@);
                i+=24;
            }else{
                put(out,i+16,@@BUILD_DEPTH@@);
                put(out,i+8,@@BUILD_DEPTH@@);
                put(out,i+8,@@BUILD_DEPTH@@);
            }
        }
    }
}
