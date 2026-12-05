package dev.nightclient.platform;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.@@COSMETICS_IDENTIFIER@@;

public final class CosmeticsBridge {
    private static final ThreadLocal<Boolean> SUSPEND=new ThreadLocal<Boolean>();

    private static final class Snapshot {
        final int[] skinPixels;
        final int skinW, skinH, skinRev;
        final boolean capeOverride, capeSuppressed;
        final int[] capePixels;
        final int capeW, capeH, capeRev;
        final Boolean slimOverride;

        Snapshot(int[] skinPixels,int skinW,int skinH,int skinRev,boolean capeOverride,boolean capeSuppressed,
                 int[] capePixels,int capeW,int capeH,int capeRev,Boolean slimOverride){
            this.skinPixels=skinPixels;this.skinW=skinW;this.skinH=skinH;this.skinRev=skinRev;
            this.capeOverride=capeOverride;this.capeSuppressed=capeSuppressed;
            this.capePixels=capePixels;this.capeW=capeW;this.capeH=capeH;this.capeRev=capeRev;
            this.slimOverride=slimOverride;
        }
    }

    private static volatile Snapshot current=new Snapshot(null,0,0,0,false,false,null,0,0,0,null);
    private static @@COSMETICS_IDENTIFIER@@ skinId;
    private static @@COSMETICS_IDENTIFIER@@ capeId;
    private static DynamicTexture uploadedSkin;
    private static int uploadedSkinRev=-1;
    private static DynamicTexture uploadedCape;
    private static int uploadedCapeRev=-1;

    private CosmeticsBridge(){}

    private static boolean hasValidSkin(Snapshot s){
        return s.skinPixels!=null && s.skinW>0 && s.skinH>0 && (long)s.skinW*s.skinH<=s.skinPixels.length;
    }

    private static boolean hasValidCape(Snapshot s){
        return !s.capeSuppressed && s.capeOverride && s.capePixels!=null && s.capeW>0 && s.capeH>0 && (long)s.capeW*s.capeH<=s.capePixels.length;
    }

    public static void update(int[] skinPixels,int skinW,int skinH,int skinRev,boolean capeOverride,
                              boolean capeSuppressed,int[] capePixels,int capeW,int capeH,int capeRev,
                              Boolean slimOverride){
        Snapshot next=new Snapshot(skinPixels,skinW,skinH,skinRev,capeOverride,capeSuppressed,capePixels,capeW,capeH,capeRev,slimOverride);
        current=next;
        reconcileReleasedTextures(next);
    }

    private static void reconcileReleasedTextures(Snapshot s){
        if(hasValidSkin(s) && hasValidCape(s))return;
        if(RenderSystem.isOnRenderThread()){
            releaseUnusedTextures();
        }else{
            Minecraft mc=Minecraft.getInstance();
            if(mc!=null)mc.execute(CosmeticsBridge::releaseUnusedTextures);
        }
    }

    private static void releaseUnusedTextures(){
        if(!RenderSystem.isOnRenderThread())return;
        Snapshot s=current;
        if(uploadedSkin!=null && !hasValidSkin(s))releaseSkin();
        if(uploadedCape!=null && !hasValidCape(s))releaseCape();
    }

    public static void suspend(boolean value){
        if(value)SUSPEND.set(Boolean.TRUE);
        else SUSPEND.remove();
    }

    public static boolean appliesTo(Object entity){
        if(Boolean.TRUE.equals(SUSPEND.get()))return false;
        Minecraft mc=Minecraft.getInstance();
        return mc!=null && entity!=null && entity==mc.player;
    }

    public static boolean capeSuppressed(){
        Snapshot s=current;
        if(RenderSystem.isOnRenderThread() && uploadedCape!=null && !hasValidCape(s))releaseCape();
        return s.capeSuppressed;
    }

    public static boolean capeOverridden(){
        Snapshot s=current;
        if(RenderSystem.isOnRenderThread() && uploadedCape!=null && !hasValidCape(s))releaseCape();
        return s.capeOverride;
    }

    public static Boolean slimOverride(){return current.slimOverride;}

    public static @@COSMETICS_IDENTIFIER@@ skinTexture(){
        if(!RenderSystem.isOnRenderThread())return null;
        Snapshot s=current;
        if(!hasValidSkin(s)){
            if(uploadedSkin!=null)releaseSkin();
            return null;
        }
        @@COSMETICS_IDENTIFIER@@ id=skinResource();
        if(uploadedSkin!=null && uploadedSkinRev==s.skinRev){
            Minecraft mc=Minecraft.getInstance();
            TextureManager manager=mc==null?null:mc.getTextureManager();
            if(manager!=null && manager.getTexture(id)==uploadedSkin)return id;
        }
        DynamicTexture next=uploadTexture(id,s.skinPixels,s.skinW,s.skinH,"nightclient:cosmetics/skin");
        if(next==null)return null;
        uploadedSkin=next;
        uploadedSkinRev=s.skinRev;
        return id;
    }

    public static @@COSMETICS_IDENTIFIER@@ capeTexture(){
        if(!RenderSystem.isOnRenderThread())return null;
        Snapshot s=current;
        if(!hasValidCape(s)){
            if(uploadedCape!=null)releaseCape();
            return null;
        }
        @@COSMETICS_IDENTIFIER@@ id=capeResource();
        if(uploadedCape!=null && uploadedCapeRev==s.capeRev){
            Minecraft mc=Minecraft.getInstance();
            TextureManager manager=mc==null?null:mc.getTextureManager();
            if(manager!=null && manager.getTexture(id)==uploadedCape)return id;
        }
        DynamicTexture next=uploadTexture(id,s.capePixels,s.capeW,s.capeH,"nightclient:cosmetics/cape");
        if(next==null)return null;
        uploadedCape=next;
        uploadedCapeRev=s.capeRev;
        return id;
    }

    private static void releaseSkin(){
        uploadedSkin=null;uploadedSkinRev=-1;
        Minecraft mc=Minecraft.getInstance();
        if(mc!=null && mc.getTextureManager()!=null)mc.getTextureManager().release(skinResource());
    }

    private static void releaseCape(){
        uploadedCape=null;uploadedCapeRev=-1;
        Minecraft mc=Minecraft.getInstance();
        if(mc!=null && mc.getTextureManager()!=null)mc.getTextureManager().release(capeResource());
    }

    public static void resourceReload(){
        uploadedSkin=null;uploadedSkinRev=-1;
        uploadedCape=null;uploadedCapeRev=-1;
    }

    public static void close(){
        if(RenderSystem.isOnRenderThread()){
            if(uploadedSkin!=null)releaseSkin();
            if(uploadedCape!=null)releaseCape();
        }else{
            uploadedSkin=null;uploadedSkinRev=-1;
            uploadedCape=null;uploadedCapeRev=-1;
        }
    }

    private static @@COSMETICS_IDENTIFIER@@ parseIdentifier(String id){
        return @@COSMETICS_IDENTIFIER_PARSE@@;
    }

    private static @@COSMETICS_IDENTIFIER@@ skinResource(){
        if(skinId==null)skinId=parseIdentifier("nightclient:cosmetics/skin");
        return skinId;
    }

    private static @@COSMETICS_IDENTIFIER@@ capeResource(){
        if(capeId==null)capeId=parseIdentifier("nightclient:cosmetics/cape");
        return capeId;
    }

    private static DynamicTexture uploadTexture(@@COSMETICS_IDENTIFIER@@ id,int[] pixels,int w,int h,final String label){
        Minecraft mc=Minecraft.getInstance();
        if(mc==null || mc.getTextureManager()==null)return null;
        NativeImage image=new NativeImage(w,h,false);
        DynamicTexture texture=null;
        try{
            for(int y=0;y<h;y++){
                int row=y*w;
                for(int x=0;x<w;x++){
                    int pixel=pixels[row+x];
                    @@COSMETICS_SET_PIXEL@@
                }
            }
            texture=new DynamicTexture(@@COSMETICS_DYN_ARGS@@ image);
            texture.upload();
            mc.getTextureManager().register(id,texture);
            return texture;
        }catch(Throwable failure){
            if(texture!=null){
                try{texture.close();}catch(Throwable ignored){}
            }else{
                try{image.close();}catch(Throwable ignored){}
            }
            return null;
        }
    }

    public static String chooseImageFile(String title){
        String lang=dev.nightclient.runtime.ClientRuntime.language();
        return openNativeFileDialog(
            sanitizeTitle(title,dev.nightclient.i18n.I18n.text(lang,"filePicker.default_image_title")),
            new String[]{"*.png","*.jpg","*.jpeg","*.webp","*.bmp"},
            dev.nightclient.i18n.I18n.text(lang,"filePicker.images")+" (*.png, *.jpg, *.jpeg, *.webp, *.bmp)");
    }

    public static String chooseAudioFile(String title){
        String lang=dev.nightclient.runtime.ClientRuntime.language();
        return openNativeFileDialog(
            sanitizeTitle(title,dev.nightclient.i18n.I18n.text(lang,"filePicker.default_audio_title")),
            new String[]{"*.mp3","*.wav"},
            dev.nightclient.i18n.I18n.text(lang,"filePicker.audio")+" (*.mp3, *.wav)");
    }

    static String openNativeFileDialog(String safeTitle,String[] patterns,String filterDesc){
        try{
            Class<?> tinyfd=Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
            Class<?> pointerBuffer=Class.forName("org.lwjgl.PointerBuffer");
            Method method=tinyfd.getMethod("tinyfd_openFileDialog",CharSequence.class,CharSequence.class,pointerBuffer,CharSequence.class,boolean.class);
            Object picked=null;
            boolean invoked=false;
            try{
                Class<?> stackClass=Class.forName("org.lwjgl.system.MemoryStack");
                Object stack=stackClass.getMethod("stackPush").invoke(null);
                try{
                    Object filters=null;
                    if(patterns!=null && patterns.length>0){
                        filters=stackClass.getMethod("mallocPointer",int.class).invoke(stack,patterns.length);
                        Method utf8=stackClass.getMethod("UTF8",CharSequence.class);
                        Method put=pointerBuffer.getMethod("put",ByteBuffer.class);
                        for(String pattern:patterns)put.invoke(filters,utf8.invoke(stack,pattern));
                        pointerBuffer.getMethod("flip").invoke(filters);
                    }
                    picked=method.invoke(null,safeTitle,"",filters,filterDesc,false);
                    invoked=true;
                }finally{
                    stackClass.getMethod("close").invoke(stack);
                }
            }catch(Throwable stackFailure){
                if(!invoked){
                    picked=method.invoke(null,safeTitle,"",null,filterDesc,false);
                    invoked=true;
                }
            }
            if(invoked)return picked==null?"":picked.toString().trim();
        }catch(Throwable ignored){}
        String sdlPicked=openSdlFileDialog(safeTitle,patterns,filterDesc);
        if(sdlPicked!=null)return sdlPicked;
        String os=System.getProperty("os.name","").toLowerCase(Locale.ROOT);
        if(!os.contains("mac")){
            try{
                Class<?> ge=Class.forName("java.awt.GraphicsEnvironment");
                if(!Boolean.TRUE.equals(ge.getMethod("isHeadless").invoke(null))){
                    Class<?> fdClass=Class.forName("java.awt.FileDialog");
                    Class<?> frameClass=Class.forName("java.awt.Frame");
                    Object dialog=fdClass.getConstructor(frameClass,String.class,int.class).newInstance(null,safeTitle,0);
                    fdClass.getMethod("setVisible",boolean.class).invoke(dialog,Boolean.TRUE);
                    Object file=fdClass.getMethod("getFile").invoke(dialog);
                    Object dir=fdClass.getMethod("getDirectory").invoke(dialog);
                    fdClass.getMethod("dispose").invoke(dialog);
                    return file==null?"":(dir==null?file.toString():dir.toString()+file.toString());
                }
            }catch(Throwable ignored){}
        }
        return "__NO_PICKER__";
    }

    private static String openSdlFileDialog(final String safeTitle,final String[] patterns,final String filterDesc){
        if(RenderSystem.isOnRenderThread())return null;
        final Minecraft mc=Minecraft.getInstance();
        if(mc==null || !mc.isRunning())return null;
        try{
            final Class<?> sdlDialog=Class.forName("org.lwjgl.sdl.SDLDialog");
            final Class<?> sdlProps=Class.forName("org.lwjgl.sdl.SDLProperties");
            final Class<?> cbClass=Class.forName("org.lwjgl.sdl.SDL_DialogFileCallback");
            final Class<?> cbInterface=Class.forName("org.lwjgl.sdl.SDL_DialogFileCallbackI");
            final Class<?> filterClass=Class.forName("org.lwjgl.sdl.SDL_DialogFileFilter");
            final Class<?> filterBufClass=Class.forName("org.lwjgl.sdl.SDL_DialogFileFilter$Buffer");
            final Class<?> memUtil=Class.forName("org.lwjgl.system.MemoryUtil");

            final Method memUTF8Str=memUtil.getMethod("memUTF8",CharSequence.class);
            final Method memUTF8Ptr=memUtil.getMethod("memUTF8",long.class);
            final Method memGetAddress=memUtil.getMethod("memGetAddress",long.class);
            final Method memFreeBuf=memUtil.getMethod("memFree",ByteBuffer.class);

            final Method createProps=sdlProps.getMethod("SDL_CreateProperties");
            final Method setStrProp=sdlProps.getMethod("SDL_SetStringProperty",int.class,CharSequence.class,CharSequence.class);
            final Method setBoolProp=sdlProps.getMethod("SDL_SetBooleanProperty",int.class,CharSequence.class,boolean.class);
            final Method setPtrProp=sdlProps.getMethod("SDL_SetPointerProperty",int.class,CharSequence.class,long.class);
            final Method setNumProp=sdlProps.getMethod("SDL_SetNumberProperty",int.class,CharSequence.class,long.class);
            final Method destroyProps=sdlProps.getMethod("SDL_DestroyProperties",int.class);
            final Method showWithProps=sdlDialog.getMethod("SDL_ShowFileDialogWithProperties",int.class,cbInterface,long.class,int.class);
            final int openFileType=sdlDialog.getField("SDL_FILEDIALOG_OPENFILE").getInt(null);

            final CountDownLatch done=new CountDownLatch(1);
            final AtomicReference<String> picked=new AtomicReference<String>(null);
            final AtomicBoolean failed=new AtomicBoolean(false);
            final AtomicBoolean dispatched=new AtomicBoolean(false);

            Object proxy=Proxy.newProxyInstance(
                cbInterface.getClassLoader(),
                new Class<?>[]{cbInterface},
                new InvocationHandler(){
                    @Override
                    public Object invoke(Object p,Method method,Object[] args) throws Throwable{
                        String name=method.getName();
                        if("invoke".equals(name) && args!=null && args.length==3){
                            try{
                                long filelist=((Number)args[1]).longValue();
                                if(filelist==0L){
                                    failed.set(true);
                                }else{
                                    long first=((Number)memGetAddress.invoke(null,filelist)).longValue();
                                    if(first==0L){
                                        picked.set("");
                                    }else{
                                        Object str=memUTF8Ptr.invoke(null,first);
                                        picked.set(str==null?"":str.toString().trim());
                                    }
                                }
                            }catch(Throwable ignored){
                                failed.set(true);
                            }finally{
                                done.countDown();
                            }
                            return null;
                        }
                        if(method.isDefault()){
                            return InvocationHandler.invokeDefault(p,method,args==null?new Object[0]:args);
                        }
                        if("equals".equals(name) && args!=null && args.length==1)return p==args[0];
                        if("hashCode".equals(name))return System.identityHashCode(p);
                        if("toString".equals(name))return "NightClientSDLDialogCallback";
                        return null;
                    }
                });

            final Object callback=cbClass.getMethod("create",cbInterface).invoke(null,proxy);
            final Method callbackFree=cbClass.getMethod("free");

            ByteBuffer nameBuf=null;
            ByteBuffer patternBuf=null;
            Object filterBuf=null;
            long filterAddr=0L;
            try{
                String sdlPattern=sdlFilterPattern(patterns);
                if(!sdlPattern.isEmpty()){
                    String label=(filterDesc!=null && !filterDesc.trim().isEmpty())?filterDesc.trim():"Files";
                    nameBuf=(ByteBuffer)memUTF8Str.invoke(null,label);
                    patternBuf=(ByteBuffer)memUTF8Str.invoke(null,sdlPattern);
                    filterBuf=filterClass.getMethod("calloc",int.class).invoke(null,1);
                    filterBufClass.getMethod("name",ByteBuffer.class).invoke(filterBuf,nameBuf);
                    filterBufClass.getMethod("pattern",ByteBuffer.class).invoke(filterBuf,patternBuf);
                    filterAddr=((Number)filterBufClass.getMethod("address").invoke(filterBuf)).longValue();
                }
            }catch(Throwable allocFailure){
                freeSdlNativeResources(callback,callbackFree,filterBuf,filterBufClass,nameBuf,patternBuf,memFreeBuf);
                return null;
            }

            final ByteBuffer fNameBuf=nameBuf;
            final ByteBuffer fPatternBuf=patternBuf;
            final Object fFilterBuf=filterBuf;
            final long fFilterAddr=filterAddr;

            try{
                mc.execute(new Runnable(){
                    @Override
                    public void run(){
                        int props=0;
                        try{
                            props=((Number)createProps.invoke(null)).intValue();
                            if(props==0){
                                failed.set(true);
                                done.countDown();
                                return;
                            }
                            if(safeTitle!=null && !safeTitle.isEmpty()){
                                setStrProp.invoke(null,props,"SDL.filedialog.title",safeTitle);
                            }
                            setBoolProp.invoke(null,props,"SDL.filedialog.many",Boolean.FALSE);
                            Object win=mc.getWindow();
                            if(win!=null){
                                try{
                                    long handle=((Number)win.getClass().getMethod("handle").invoke(win)).longValue();
                                    if(handle!=0L){
                                        setPtrProp.invoke(null,props,"SDL.filedialog.window",handle);
                                    }
                                }catch(Throwable ignored){}
                            }
                            if(fFilterAddr!=0L){
                                setPtrProp.invoke(null,props,"SDL.filedialog.filters",fFilterAddr);
                                setNumProp.invoke(null,props,"SDL.filedialog.nfilters",1L);
                            }
                            dispatched.set(true);
                            showWithProps.invoke(null,openFileType,callback,0L,props);
                        }catch(Throwable failure){
                            dispatched.set(false);
                            failed.set(true);
                            done.countDown();
                        }finally{
                            if(props!=0){
                                try{destroyProps.invoke(null,props);}catch(Throwable ignored){}
                            }
                        }
                    }
                });
            }catch(Throwable submitFailure){
                freeSdlNativeResources(callback,callbackFree,fFilterBuf,filterBufClass,fNameBuf,fPatternBuf,memFreeBuf);
                return null;
            }

            boolean completed=false;
            while(!completed){
                try{
                    if(done.await(250L,TimeUnit.MILLISECONDS)){
                        completed=true;
                    }else if(!mc.isRunning()){
                        return "";
                    }
                }catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                    return "";
                }
            }

            Runnable cleanup=new Runnable(){
                @Override
                public void run(){
                    freeSdlNativeResources(callback,callbackFree,fFilterBuf,filterBufClass,fNameBuf,fPatternBuf,memFreeBuf);
                }
            };
            if(dispatched.get() && mc.isRunning()){
                try{mc.execute(cleanup);}catch(Throwable ignored){}
            }else if(!dispatched.get()){
                cleanup.run();
            }

            if(failed.get())return null;
            return picked.get();
        }catch(Throwable ignored){
            return null;
        }
    }

    private static void freeSdlNativeResources(Object callback,Method callbackFree,Object filterBuf,
                                               Class<?> filterBufClass,ByteBuffer nameBuf,ByteBuffer patternBuf,
                                               Method memFreeBuf){
        if(callback!=null && callbackFree!=null){
            try{callbackFree.invoke(callback);}catch(Throwable ignored){}
        }
        if(filterBuf!=null && filterBufClass!=null){
            try{filterBufClass.getMethod("free").invoke(filterBuf);}catch(Throwable ignored){}
        }
        if(nameBuf!=null && memFreeBuf!=null){
            try{memFreeBuf.invoke(null,nameBuf);}catch(Throwable ignored){}
        }
        if(patternBuf!=null && memFreeBuf!=null){
            try{memFreeBuf.invoke(null,patternBuf);}catch(Throwable ignored){}
        }
    }

    private static String sdlFilterPattern(String[] patterns){
        if(patterns==null || patterns.length==0)return "";
        StringBuilder sb=new StringBuilder();
        for(String raw:patterns){
            if(raw==null)continue;
            String ext=raw.trim();
            while(ext.startsWith("*") || ext.startsWith("."))ext=ext.substring(1);
            StringBuilder clean=new StringBuilder();
            for(int i=0;i<ext.length();i++){
                char c=ext.charAt(i);
                if((c>='a' && c<='z') || (c>='A' && c<='Z') || (c>='0' && c<='9') || c=='-' || c=='_' || c=='.'){
                    clean.append(c);
                }
            }
            if(clean.length()>0){
                if(sb.length()>0)sb.append(';');
                sb.append(clean);
            }
        }
        return sb.toString();
    }

    private static String sanitizeTitle(String title,String fallback){
        if(title==null || title.trim().isEmpty())return fallback;
        StringBuilder out=new StringBuilder();
        for(int i=0;i<title.length() && out.length()<64;i++){
            char c=title.charAt(i);
            if(c>=' ' && c!='"' && c!='\'' && c!='`' && c!='\\' && c!='$')out.append(c);
        }
        String text=out.toString().trim();
        return text.isEmpty()?fallback:text;
    }
}
