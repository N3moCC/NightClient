package dev.nightclient.platform;

import dev.nightclient.api.InventorySlot;
import dev.nightclient.api.PlayerHealthView;
import dev.nightclient.api.PlayerPingView;
import dev.nightclient.api.PotionView;
import dev.nightclient.api.TotemCounterView;
import dev.nightclient.api.VitalsView;
import dev.nightclient.api.TargetView;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Waypoint;
import dev.nightclient.runtime.BetterChatLogic;
import dev.nightclient.runtime.ClientRuntime;
import dev.nightclient.runtime.ChatCoordinateParser;
import dev.nightclient.runtime.CombatTagDetector;
import dev.nightclient.runtime.CombatTagTracker;
import dev.nightclient.runtime.PendingLeaveGuard;
import dev.nightclient.runtime.EnchantGlintLogic;
import dev.nightclient.runtime.HwPvpAndEventsLogic;
import dev.nightclient.runtime.HwPvpAndEventsLogic.HwConsumableKind;
import dev.nightclient.runtime.ItemScrollerLogic;
import dev.nightclient.runtime.SoundControlLogic;
import dev.nightclient.runtime.TapeMouseLogic;
import dev.nightclient.runtime.TooltipsLogic;
import dev.nightclient.renderer.TooltipOverlayRenderer;
import dev.nightclient.platform.mixin.ContainerFeatureAccessor;
import dev.nightclient.platform.mixin.HwTextDisplayAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
@@WORLD_IMPORTS@@

public final class WorldFeatureBridge {
    private static final EquipmentSlot[] ARMOR={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final ItemStack[] armorStacks=new ItemStack[4];
    private static List<InventorySlot> armor=Collections.emptyList();
    private static List<PotionView> potions=Collections.emptyList();
    private static VitalsView vitals=VitalsView.EMPTY;
    private static Object world,player;
    private static int tick=Integer.MIN_VALUE;
    private static int snapshotFlags=-1;
    private static LivingEntity attacked;
    private static long attackNanos;
    private static LivingEntity targetEspAttacked;
    private static long targetEspAttackNanos;
    private static Object targetEspWorld;
    private static int targetEspLosTick=Integer.MIN_VALUE;
    private static int targetEspLosEntityId=Integer.MIN_VALUE;
    private static double targetEspLosCamX=Double.NaN,targetEspLosCamY=Double.NaN,targetEspLosCamZ=Double.NaN;
    private static boolean targetEspLosVisible=false;
    private static int targetEspPickTick=Integer.MIN_VALUE;
    private static Object targetEspPickLevel;
    private static double targetEspPickEyeX=Double.NaN,targetEspPickEyeY=Double.NaN,targetEspPickEyeZ=Double.NaN;
    private static double targetEspPickLookX=Double.NaN,targetEspPickLookY=Double.NaN,targetEspPickLookZ=Double.NaN;
    private static double targetEspPickReach=Double.NaN;
    private static int targetEspPickFlags=Integer.MIN_VALUE;
    private static LivingEntity targetEspPickCached;
    private static final double[] BOX_PROJ_SCRATCH=new double[5];
    private static final Map<Integer,LivingEntity> damageTargets=new LinkedHashMap<Integer,LivingEntity>();
    private static Object gestureScreen;
    private static ItemStack gestureItem=ItemStack.EMPTY;
    private static final java.util.Set<Integer> dragged=new java.util.HashSet<Integer>();
    private static long lastScrollNanos,lastDragNanos;
    private static volatile Policy policy=Policy.EMPTY;
    private static long policyRevision=Long.MIN_VALUE;
    private static int policyTick=Integer.MIN_VALUE;
    private static boolean deathLatched=false;
    private static double prevPlayerX=0,prevPlayerZ=0;
    private static double playerSpeedBps=0;
    private static final Map<UUID,Long> enchantedAppleUntil=new HashMap<UUID,Long>();
    private static final Map<UUID,Integer> totemPops=new HashMap<UUID,Integer>();
    private static final Map<UUID,Long> totemLastPopMs=new HashMap<UUID,Long>();
    private static final List<Long> lmbClicks=new ArrayList<Long>();
    private static final List<Long> rmbClicks=new ArrayList<Long>();
    private static boolean prevAttackDown=false,prevUseDown=false;
    private static Object spawnLockedLevel;
    private static String spawnLockedKey="";
    private static volatile long lastPvpHitNanos=0L;
    private static volatile long lastLeaveBlockedNanos=0L;
    private static volatile String lastLeaveBlockedReason="";
    private static long lastCtWarnChatNanos=0L;
    private static volatile int reloadGeneration=0;
    private static final java.util.regex.Pattern JSON_TEXT_PATTERN=java.util.regex.Pattern.compile("\"(?:text|translate)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
    private static final Map<Integer,Boolean> losCache=new HashMap<Integer,Boolean>();
    private static int losCacheTick=Integer.MIN_VALUE;
    private static double losCamX=Double.NaN,losCamY=Double.NaN,losCamZ=Double.NaN;
    private static boolean chatPrevScissor=false;
    private static final int[] chatPrevScissorBox=new int[4];
    private static final BetterChatLogic.DuplicateTracker chatDedup=new BetterChatLogic.DuplicateTracker(10);
    private static float chatSlideOffset=0f,chatBoxW=0f,chatBoxH=0f,chatBoxAlpha=0f;
    private static float chatTextOriginX=4f,chatTextOriginBottomY=0f,chatHudScale=1f;
    private static boolean chatTransformActive=false,chatClipActive=false,chatLastOriginValid=false;
    private static int chatClipX1=0,chatClipY1=0,chatClipX2=0,chatClipY2=0;
    private static long chatLastRenderNanos=0L;
    private static boolean chatCardActive=false;
    private static String savedChatDraft="";
    private static boolean chatJustSubmitted=false;
    private static String chatToastText="";
    private static long chatToastNanos=0L;
    private static boolean blockLerpValid=false;
    private static double blockLerpMinX,blockLerpMinY,blockLerpMinZ,blockLerpMaxX,blockLerpMaxY,blockLerpMaxZ;
    private static long blockLerpLastNanos=0L;
    private static double glintAccumMillis=0.0;
    private static long glintLastRealMs=0L;
    private static long glintLastUploadMs=0L;
    private static int glintLastColor=0;
    private static float glintLastIntensity=-1f;
    private static boolean glintActiveOverride=false;
    private static Object glintLastResourceManager=null;
    private static final Map<String,int[]> glintBasePixels=new HashMap<String,int[]>();
    private static final Map<String,int[]> glintBaseDims=new HashMap<String,int[]>();
    private static final Map<String,net.minecraft.client.renderer.texture.DynamicTexture> glintTextures=new HashMap<String,net.minecraft.client.renderer.texture.DynamicTexture>();
    private static final ItemStack[] tooltipItemCache=new ItemStack[56];
    private static ItemStack hoveredTooltipStack=ItemStack.EMPTY;
    private static TooltipsLogic.HwItemInfo hoveredHwInfo=TooltipsLogic.HwItemInfo.NONE;
    private static long hoveredTooltipNanos=0L;
    private static ItemStack lockedPeekStack=ItemStack.EMPTY;
    private static float lockedAnchorX=0f,lockedAnchorY=0f,lockedAnchorW=0f,lockedAnchorH=0f;
    private static float lastTooltipRectX=0f,lastTooltipRectY=0f,lastTooltipRectW=0f,lastTooltipRectH=0f;
    private static long lastTooltipRectNanos=0L;
    private static boolean altTogglePrevDown=false;
    private static boolean altFlippedPeekMode=false;
    private static final float[] lastLockedPeekBounds=new float[4];
    private static boolean lastLockedPeekBoundsValid=false;
    private static Object lastCenteredContainerScreen=null;
    private static final CombatTagTracker combatTagTracker=new CombatTagTracker();
    private static volatile long lastOutgoingPlayerAttackNanos=0L;
    private static volatile int lastOutgoingAttackedPlayerId=Integer.MIN_VALUE;
    private static volatile int localPlayerEntityId=Integer.MIN_VALUE;
    private static volatile long lastUnattributedHurtNanos=0L;
    private static volatile long lastNettyDamageNanos=0L;
    private static volatile long lastConfirmedNonPvpDamageNanos=0L;
    private static boolean replayingPendingLeave=false;
    private static final PendingLeaveGuard pendingLeaveGuard=new PendingLeaveGuard();
    private static Object pendingDisconnectScreen;
    private static final class BrokenBlockEntry {
        final String path;
        final long expiresNanos;
        BrokenBlockEntry(String path,long expiresNanos){this.path=path;this.expiresNanos=expiresNanos;}
    }
    private static final Map<Long,BrokenBlockEntry> recentBrokenBlocks=new LinkedHashMap<Long,BrokenBlockEntry>(24,0.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Long,BrokenBlockEntry> eldest){return size()>24;}
    };
    private static final java.util.IdentityHashMap<Object,Integer> customTntSoundTags=new java.util.IdentityHashMap<Object,Integer>();
    private static final Map<Integer,Integer> tntLastCountdownTick=new HashMap<Integer,Integer>();
    private static int lastHwHoloScanTick=Integer.MIN_VALUE;
    private static int lastTapeHurtTime=0;
    private static net.minecraft.client.KeyMapping tapeHeldMapping=null;
    private static net.minecraft.client.KeyMapping tapePulseMapping=null;
    private static boolean armorHitColorActive=false;
    private static final dev.nightclient.runtime.TabAnimationLogic tabAnimator=new dev.nightclient.runtime.TabAnimationLogic();
    private static final Map<String,Long> leaveCommandWarnings=new LinkedHashMap<String,Long>(16,0.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Long> eldest){return size()>64;}
    };
    private static volatile String lastTabHeader="";
    private static final class KillVictimTrack {
        final int entityId;
        final boolean isPlayer;
        LivingEntity entityRef;
        double x,y,z,groundY;
        float bbH,yaw,lastHp;
        long lastAttackNanos;
        long lastSeenNanos;
        KillVictimTrack(int id,boolean isPlayer){this.entityId=id;this.isPlayer=isPlayer;}
    }
    private static final class HiddenCorpseEntry {
        final int entityId;
        double x,y,z;
        final long expiresNanos;
        HiddenCorpseEntry(int entityId,double x,double y,double z,long expiresNanos){
            this.entityId=entityId;this.x=x;this.y=y;this.z=z;this.expiresNanos=expiresNanos;
        }
    }
    private static final class PendingDroneBlast {
        final double x,groundY,z;
        final float scale,speed;
        final long impactAtNanos;
        final long smokeUntilNanos;
        boolean burstFired;
        int smokeTick;
        PendingDroneBlast(double x,double groundY,double z,float scale,float speed,long now){
            this.x=x;this.groundY=groundY;this.z=z;this.scale=scale;this.speed=speed;
            long delayNs=(long)((dev.nightclient.renderer.killeffects.KillEffectsEngine.DRONE_IMPACT_SEC/Math.max(0.45f,speed))*1_000_000_000.0);
            this.impactAtNanos=now+delayNs;
            this.smokeUntilNanos=this.impactAtNanos+(long)((14.0/Math.max(0.45f,speed))*1_000_000_000.0);
        }
    }
    private static final class AbyssVictimEntry {
        static final int MODE_ABYSS=0;
        static final int MODE_PYRE=1;
        static final int MODE_DRONE=2;
        final LivingEntity entity;
        final double x,groundY,z;
        final float bbH,yaw,scale,speed;
        final long startNanos;
        final int modeKind;
        boolean burstFired;
        int tickCount;
        AbyssVictimEntry(LivingEntity entity,double x,double groundY,double z,float bbH,float yaw,float scale,float speed,long now,int modeKind){
            this.entity=entity;this.x=x;this.groundY=groundY;this.z=z;this.bbH=bbH;this.yaw=yaw;this.scale=scale;this.speed=speed;this.startNanos=now;this.modeKind=modeKind;
        }
    }
    public static final class AbyssVictimView {
        public LivingEntity entity;
        public double x,y,z;
        public float yaw;
        public float scaleXZ=1.0f;
        public float scaleY=1.0f;
        public boolean onFire;
        public boolean redGlow;
        public boolean darkLit;
    }
    private static final Map<Integer,KillVictimTrack> killTrackedVictims=new LinkedHashMap<Integer,KillVictimTrack>();
    private static final Map<Integer,Long> killTriggeredDedup=new HashMap<Integer,Long>();
    private static final List<HiddenCorpseEntry> hiddenCorpses=new ArrayList<HiddenCorpseEntry>();
    private static final List<PendingDroneBlast> pendingDroneBlasts=new ArrayList<PendingDroneBlast>();
    private static final List<AbyssVictimEntry> abyssVictims=new ArrayList<AbyssVictimEntry>();
    private static final java.util.Random killParticleRng=new java.util.Random(0x4B494C4C50415254L);
    private static volatile boolean renderingAbyssVictim;

    private WorldFeatureBridge(){}

    public static final class Policy {
        static final Policy EMPTY=new Policy(null);
        public final boolean hitColor,hitColorArmor,hitboxFill,noHurtCam,ownNametag,invisibleArmorNametag,invisibleArmorHitbox,fullBright,waterOverlay,waterFog,lavaFog,itemPhysics,grounded,hitbox,players,mobs,items,eyeLine,lowFire,hideFire,noTotem,noPumpkin,noPowderSnow,noBlockOverlay,noPortal,noNausea,noVignette,noBossBar,noParticles,noBlockParticles,blockOverlay,enchantGlint,hwHelperEsp,targetEsp;
        public final int hurtColor,boxColor;
        public final float illumination,rotationSpeed,lineWidth,range,fireOffset;
        Policy(Settings s){
            hitColor=!FeaturePolicy.isBlocked("hitColor")&&s!=null&&s.hitColor.enabled&&!"hitbox".equals(s.hitColor.mode);
            hitColorArmor=hitColor&&s.hitColor.armor;
            hitboxFill=!FeaturePolicy.isBlocked("hitColor")&&s!=null&&s.hitColor.enabled&&!"entity".equals(s.hitColor.mode);
            hurtColor=s==null?0xffff0000:(Math.round(((s.hitColor.color>>>24)&255)*s.hitColor.opacity)<<24)|(s.hitColor.color&0xffffff);
            boolean nt=!FeaturePolicy.isBlocked("nametags")&&s!=null&&s.nametags!=null&&s.nametags.enabled;
            boolean nr=!FeaturePolicy.isBlocked("noRender")&&s!=null&&s.noRender!=null&&s.noRender.enabled;
            noHurtCam=nr&&s.noRender.hurtCam;
            ownNametag=nt&&!FeaturePolicy.isBlocked("nametags.ownNametag")&&s.nametags.ownNametag;
            invisibleArmorNametag=nt&&!FeaturePolicy.isBlocked("nametags.invisibleArmor")&&s.nametags.invisibleArmorNametag;
            invisibleArmorHitbox=!FeaturePolicy.isBlocked("hitbox")&&!FeaturePolicy.isBlocked("nametags.invisibleArmor")&&s!=null&&s.hitbox!=null&&s.hitbox.invisibleArmored;
            fullBright=!FeaturePolicy.isBlocked("fullBright")&&s!=null&&s.fullBright!=null&&s.fullBright.enabled;illumination=s==null||s.fullBright==null?1:s.fullBright.strength;
            waterOverlay=nr&&s.noRender.waterOverlay;
            waterFog=nr&&s.noRender.waterFog;
            lavaFog=nr&&s.noRender.lavaFog;
            boolean nrFire=nr&&!FeaturePolicy.isBlocked("lowFire")&&s.noRender.fire;
            lowFire=nrFire;
            hideFire=nrFire&&s.noRender.hideFire;
            fireOffset=nrFire?s.noRender.fireOffset:0;
            noTotem=nr&&s.noRender.totem;noPumpkin=nr&&s.noRender.pumpkin;noPowderSnow=nr&&s.noRender.powderSnow;
            noBlockOverlay=nr&&s.noRender.blockOverlay;noPortal=nr&&s.noRender.portal;noNausea=nr&&s.noRender.nausea;
            noVignette=nr&&s.noRender.vignette;noBossBar=nr&&s.noRender.bossBar;noParticles=nr&&s.noRender.particles;noBlockParticles=nr&&s.noRender.blockParticles;
            blockOverlay=!FeaturePolicy.isBlocked("blockOverlay")&&s!=null&&s.blockOverlay!=null&&s.blockOverlay.enabled;
            hwHelperEsp=!FeaturePolicy.isBlocked("hwhelper.zones")&&s!=null&&s.hwhelper!=null&&s.hwhelper.enabled&&s.hwhelper.esp!=null&&s.hwhelper.esp.enabled&&(s.hwhelper.esp.stun||s.hwhelper.esp.explosiveTrap||s.hwhelper.esp.trap||s.hwhelper.esp.snowball||s.hwhelper.esp.jakeLuminaire||s.hwhelper.esp.drillHelper);
            targetEsp=!FeaturePolicy.isBlocked("targetEsp")&&s!=null&&s.targetEsp!=null&&s.targetEsp.enabled;
            enchantGlint=!FeaturePolicy.isBlocked("enchantGlint")&&s!=null&&s.enchantGlint!=null&&s.enchantGlint.enabled;
            itemPhysics=!FeaturePolicy.isBlocked("itemPhysics")&&s!=null&&s.itemPhysics.enabled;grounded=s!=null&&s.itemPhysics.grounded;rotationSpeed=s==null?1:s.itemPhysics.rotationSpeed;
            hitbox=!FeaturePolicy.isBlocked("hitbox")&&s!=null&&s.hitbox.enabled;players=s!=null&&s.hitbox.players;mobs=s!=null&&s.hitbox.mobs;items=s!=null&&s.hitbox.items;
            eyeLine=s!=null&&s.hitbox.eyeLine;boxColor=s==null?-1:s.hitbox.color;
            lineWidth=s==null?1:s.hitbox.lineWidth;range=s==null?64:s.hitbox.range;
        }
    }
    public static Policy policy(){return policy;}
    public static boolean beginArmorHitColor(boolean hurt){boolean prev=armorHitColorActive;armorHitColorActive=hurt&&policy.hitColorArmor;return prev;}
    public static void endArmorHitColor(boolean prev){armorHitColorActive=prev;}
    public static boolean isArmorHitColorActive(){return armorHitColorActive&&policy.hitColorArmor;}
    public static int reloadGeneration(){return reloadGeneration;}
    public static void resourceReload(){
        reloadGeneration++;
        glintBasePixels.clear();glintBaseDims.clear();glintTextures.clear();
        glintLastResourceManager=null;glintLastIntensity=-1f;
    }
    public static void close(){
        if(glintActiveOverride){
            Minecraft mc=Minecraft.getInstance();
            if(mc!=null&&mc.getTextureManager()!=null&&com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()){
                String[] paths=new String[]{@@GLINT_TEXTURE_PATHS@@};
                for(String p:paths){try{mc.getTextureManager().release(parseWorldId(p));}catch(Throwable ignored){}}
            }
            glintActiveOverride=false;
        }
        glintBasePixels.clear();glintBaseDims.clear();glintTextures.clear();
        glintLastResourceManager=null;glintLastIntensity=-1f;
        clear();
    }
    public static void tick(){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        long revision=(runtime==null?0:runtime.settingsRevision())^(FeaturePolicy.revision()*31L);int playerTick=mc.player==null?0:mc.player.tickCount;
        if(policyRevision!=revision){policy=new Policy(runtime==null?null:runtime.settings());policyRevision=revision;policyTick=playerTick;}
        if(world!=mc.level||player!=mc.player){clear();world=mc.level;player=mc.player;}
        if(mc.player==null||mc.level==null||runtime==null)return;
        Settings s=runtime.settings();
        if(FeaturePolicy.isBlocked("damageSplash")||!s.damageSplash.enabled){damageTargets.clear();runtime.damageIndicators().clear();}
        else if(tick!=playerTick){
            double damageTime=ClientRuntime.nowSeconds();
            for(java.util.Iterator<Map.Entry<Integer,LivingEntity>> it=damageTargets.entrySet().iterator();it.hasNext();){
                Map.Entry<Integer,LivingEntity> row=it.next();LivingEntity entity=row.getValue();
                if(!runtime.damageIndicators().sample(row.getKey(),entity.getHealth()+entity.getAbsorptionAmount(),entity.getX(),entity.getY()+entity.getBbHeight()*.8,entity.getZ(),damageTime))it.remove();
            }
        }
        boolean dead=mc.player.getHealth()<=0;
        if(dead&&!deathLatched){
            deathLatched=true;
            if(!FeaturePolicy.isBlocked("waypoints")&&s.waypoints!=null&&s.waypoints.deathPoints){
                if(s.waypoints.addDeath(mc.player.getX(),mc.player.getY(),mc.player.getZ(),@@DIMENSION@@,currentWorldId(),currentWorldLabel())!=null)runtime.changed();
            }
        }else if(!dead)deathLatched=false;
        if(tick!=playerTick){
            double dx=mc.player.getX()-prevPlayerX;
            double dz=mc.player.getZ()-prevPlayerZ;
            playerSpeedBps=Math.sqrt(dx*dx+dz*dz)*20.0;
            prevPlayerX=mc.player.getX();
            prevPlayerZ=mc.player.getZ();

            if(mc.options!=null){
                boolean attackDown=mc.options.keyAttack.isDown();
                if(attackDown&&!prevAttackDown)lmbClicks.add(System.currentTimeMillis());
                prevAttackDown=attackDown;

                boolean useDown=mc.options.keyUse.isDown();
                if(useDown&&!prevUseDown)rmbClicks.add(System.currentTimeMillis());
                prevUseDown=useDown;
            }

            long cutoff=System.currentTimeMillis()-1000L;
            lmbClicks.removeIf(t->t<cutoff);
            rmbClicks.removeIf(t->t<cutoff);

            if(!totemPops.isEmpty()&&(s.nametags==null||s.nametags.totemResetOnDeath)){
                for(Player other:mc.level.players()){
                    if(other!=null&&(!other.isAlive()||other.getHealth()<=0f)){
                        UUID id=other.getUUID();
                        totemPops.remove(id);
                        totemLastPopMs.remove(id);
                    }
                }
            }
            if(@@SCREEN@@ instanceof AbstractContainerScreen&&!FeaturePolicy.isBlocked("hwhelper.aucprice")&&runtime.hwhelper()!=null&&s.hwhelper!=null&&s.hwhelper.enabled&&s.hwhelper.aucprice.enabled){
                formatScreenTitle(@@SCREEN@@,runtime);
            }
            localPlayerEntityId=mc.player.getId();
            if(!mc.player.isAlive()||mc.player.getHealth()<=0f){
                clearCombatState();
            }else{
                pollPendingSafeLeave(mc,runtime);
                if(mc.player==null||mc.level==null){clear();world=mc.level;player=mc.player;return;}
            }
            syncEnchantGlint(mc,runtime);
            tickTntCountdownSounds(mc,runtime);
            pollPendingHwUse(mc,runtime);
            pollExplosiveThingCooldown(mc,runtime);
            pollHwTrapActionTimer(mc,runtime);
            syncHwHolograms(mc,runtime);
            tickTapeMouse(mc,runtime);
            tickKillEffects(mc,runtime);
            WorldMapBridge.tick();
            if(mc.player==null||mc.level==null){clear();world=mc.level;player=mc.player;return;}
        }
        if(mc.player==null||mc.level==null)return;
        boolean needPotions=(!FeaturePolicy.isBlocked("potions")&&s.potions.enabled)
            ||(!FeaturePolicy.isBlocked("effectAlert")&&s.effectAlert!=null&&s.effectAlert.enabled)
            ||(!FeaturePolicy.isBlocked("hwhelper.timers")&&s.hwhelper!=null&&s.hwhelper.enabled&&s.hwhelper.timers!=null&&s.hwhelper.timers.enabled&&s.hwhelper.timers.snowball);
        boolean needArmor=!FeaturePolicy.isBlocked("armor")&&s.armor.enabled;
        int flags=(needArmor?1:0)|(needPotions?2:0)|(!FeaturePolicy.isBlocked("food")&&s.food.enabled?4:0);
        if(tick==mc.player.tickCount&&flags==snapshotFlags)return;tick=mc.player.tickCount;snapshotFlags=flags;
        if(needArmor){
            List<InventorySlot> next=new ArrayList<InventorySlot>(4);
            for(int i=0;i<4;i++){
                ItemStack stack=mc.player.getItemBySlot(ARMOR[i]);armorStacks[i]=stack.isEmpty()?ItemStack.EMPTY:stack.copy();
                String armorName=stack.isEmpty()?"":formattedText(stack.getHoverName());
                if(!stack.isEmpty()&&armorName.isEmpty())armorName=stack.getHoverName().getString();
                next.add(new InventorySlot(100+i,itemId(stack),armorName,stack.getCount(),stack.getDamageValue(),stack.getMaxDamage(),stack.isEnchanted()));
            }
            armor=Collections.unmodifiableList(next);
        }else{armor=Collections.emptyList();Arrays.fill(armorStacks,null);}
        if(needPotions){
            List<PotionView> next=new ArrayList<PotionView>();
            for(MobEffectInstance instance:mc.player.getActiveEffects()){
                MobEffect effect=@@EFFECT_VALUE@@;
                next.add(new PotionView(@@EFFECT_ID@@,effect.getDisplayName().getString(),instance.getAmplifier(),effect.getColor(),@@EFFECT_DURATION@@,effect.isBeneficial()));
            }
            Collections.sort(next,(a,b)->a.id.compareTo(b.id));potions=Collections.unmodifiableList(next);
        }else potions=Collections.emptyList();
        vitals=new VitalsView(mc.player.getFoodData().getFoodLevel(),mc.player.getFoodData().getSaturationLevel(),true,hungerVisible(mc));
        if(!( @@SCREEN@@ instanceof AbstractContainerScreen)){bulkDrag=false;bulkDropHeld=false;gestureScreen=null;gestureItem=ItemStack.EMPTY;dragged.clear();lastDragNanos=0L;hoveredTooltipStack=ItemStack.EMPTY;hoveredHwInfo=TooltipsLogic.HwItemInfo.NONE;lockedPeekStack=ItemStack.EMPTY;lastLockedPeekBoundsValid=false;lastCenteredContainerScreen=null;altFlippedPeekMode=false;altTogglePrevDown=false;}
    }
    private static void clear(){armorHitColorActive=false;tabAnimator.reset();leaveCommandWarnings.clear();lastTabHeader="";armor=Collections.emptyList();potions=Collections.emptyList();vitals=VitalsView.EMPTY;Arrays.fill(armorStacks,null);Arrays.fill(tooltipItemCache,null);tick=Integer.MIN_VALUE;attacked=null;attackNanos=0;targetEspAttacked=null;targetEspAttackNanos=0L;targetEspWorld=null;targetEspLosTick=Integer.MIN_VALUE;targetEspLosEntityId=Integer.MIN_VALUE;targetEspPickTick=Integer.MIN_VALUE;targetEspPickLevel=null;targetEspPickCached=null;CustomModelBridge.clearTargetEsp();CustomModelBridge.clearKillEffects();killTrackedVictims.clear();killTriggeredDedup.clear();hiddenCorpses.clear();pendingDroneBlasts.clear();abyssVictims.clear();renderingAbyssVictim=false;clearCombatState();localPlayerEntityId=Integer.MIN_VALUE;replayingPendingLeave=false;lastLeaveBlockedNanos=0L;lastLeaveBlockedReason="";lastCtWarnChatNanos=0L;bulkDrag=false;bulkDropHeld=false;gestureScreen=null;gestureItem=ItemStack.EMPTY;dragged.clear();lastDragNanos=0L;deathLatched=false;spawnLockedLevel=null;spawnLockedKey="";enchantedAppleUntil.clear();totemPops.clear();totemLastPopMs.clear();damageTargets.clear();losCache.clear();losCacheTick=Integer.MIN_VALUE;blockLerpValid=false;tntLastCountdownTick.clear();recentBrokenBlocks.clear();customTntSoundTags.clear();lastHwHoloScanTick=Integer.MIN_VALUE;hoveredTooltipStack=ItemStack.EMPTY;hoveredHwInfo=TooltipsLogic.HwItemInfo.NONE;lockedPeekStack=ItemStack.EMPTY;lastLockedPeekBoundsValid=false;lastCenteredContainerScreen=null;releaseTapeMouseKeys(Minecraft.getInstance());WavyCapeBridge.clear();WorldMapBridge.clear();ClientRuntime runtime=ClientRuntime.get();if(runtime!=null){runtime.damageIndicators().clear();if(runtime.hwhelper()!=null)runtime.hwhelper().trapActionTimer().reset();}}
    public static List<InventorySlot> armor(float delta){tick();return armor;}
    public static List<PotionView> potions(float delta){tick();return potions;}
    private static boolean hungerVisible(Minecraft mc){return mc.player!=null&&mc.getCameraEntity()==mc.player&&!@@FOOD_HUD_HIDDEN@@&&mc.gameMode!=null&&mc.gameMode.canHurtPlayer()&&!(mc.player.getVehicle() instanceof LivingEntity&&((LivingEntity)mc.player.getVehicle()).showVehicleHealth());}
    public static VitalsView vitals(float delta){
        tick();boolean visible=hungerVisible(Minecraft.getInstance());

        if(vitals.available&&vitals.hungerVisible!=visible)vitals=new VitalsView(vitals.hunger,vitals.saturation,true,visible);
        return vitals;
    }
    public static ItemStack cachedArmorStack(int slot){return slot>=100&&slot<=103&&armorStacks[slot-100]!=null?armorStacks[slot-100]:ItemStack.EMPTY;}
    public static ItemStack cachedTooltipStack(int slot){
        int idx=slot-300;
        return idx>=0&&idx<tooltipItemCache.length&&tooltipItemCache[idx]!=null?tooltipItemCache[idx]:ItemStack.EMPTY;
    }
    public static ItemStack cachedTargetStack(int slot){
        if(attacked==null||slot<200||slot>205)return ItemStack.EMPTY;
        EquipmentSlot[] slots={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};return attacked.getItemBySlot(slots[slot-200]);
    }
    private static String itemId(ItemStack stack){return stack.isEmpty()?"minecraft:air":@@ITEM_REGISTRY@@.getKey(stack.getItem()).toString();}
    public static void attack(Player source,Entity entity){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(source!=mc.player||runtime==null)return;
        boolean damageOn=!FeaturePolicy.isBlocked("damageSplash")&&runtime.settings().damageSplash.enabled;
        Settings.TargetEsp teCfg=runtime.settings().targetEsp;
        boolean targetEspOn=!FeaturePolicy.isBlocked("targetEsp")&&teCfg!=null&&teCfg.enabled;
        boolean critical=false;
        if((damageOn||targetEspOn)&&entity instanceof LivingEntity&&entity!=source){
            critical=source.fallDistance>0&&!source.@@GROUND_METHOD@@()&&!source.isInWater()&&!source.onClimbable()&&!source.isPassenger()&&!source.isSprinting()&&source.getAttackStrengthScale(.5f)>.9f&&!source.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS);
        }
        if(damageOn&&entity instanceof LivingEntity&&entity!=source){
            LivingEntity living=(LivingEntity)entity;
            double damageTime=ClientRuntime.nowSeconds();float health=living.getHealth()+living.getAbsorptionAmount();
            runtime.damageIndicators().sample(entity.getId(),health,entity.getX(),entity.getY()+entity.getBbHeight()*.8,entity.getZ(),damageTime);
            runtime.damageIndicators().attack(entity.getId(),health,critical,damageTime);
            damageTargets.remove(entity.getId());
            if(damageTargets.size()>=64)damageTargets.remove(damageTargets.keySet().iterator().next());
            damageTargets.put(entity.getId(),living);
        }
        if(entity instanceof LivingEntity&&entity!=source){
            LivingEntity living=(LivingEntity)entity;
            if(entity instanceof Player&&isRealPlayer(mc,(Player)entity)){
                lastOutgoingPlayerAttackNanos=System.nanoTime();
                lastOutgoingAttackedPlayerId=entity.getId();
            }
            if(targetEspOn&&isEligibleTargetEsp(mc,living,teCfg)){
                targetEspAttacked=living;
                targetEspAttackNanos=System.nanoTime();
                targetEspWorld=mc.level;
                CustomModelBridge.onTargetEspAttack(living.getId(),critical,teCfg);
            }
            recordKillEffectAttack(mc,runtime,living);
            if(!FeaturePolicy.isBlocked("target")&&runtime.settings().target.enabled){attacked=living;attackNanos=System.nanoTime();world=mc.level;player=mc.player;}
        }else if(!FeaturePolicy.isBlocked("target")&&runtime.settings().target.enabled){attacked=null;attackNanos=0;}
    }
    private static boolean isEligibleTargetEsp(Minecraft mc,LivingEntity e,Settings.TargetEsp cfg){
        if(e==null||e==mc.player||e.isRemoved()||!e.isAlive()||e.isSpectator())return false;
        if(e instanceof net.minecraft.world.entity.decoration.ArmorStand)return false;
        if(e instanceof Player){
            if(!cfg.players)return false;
            Player p=(Player)e;
            if(p.isInvisible()){
                for(EquipmentSlot slot:ARMOR){
                    if(!p.getItemBySlot(slot).isEmpty())return true;
                }
                return false;
            }
            return true;
        }
        if(!cfg.mobs)return false;
        return !e.isInvisible();
    }
    private static boolean hasTargetEspLineOfSight(Minecraft mc,Vec3 from,LivingEntity entity,Vec3 pos){
        if(mc.level==null||mc.player==null||from==null||entity==null)return true;
        int curTick=mc.player.tickCount;
        int id=entity.getId();
        if(curTick==targetEspLosTick&&id==targetEspLosEntityId
            &&Math.abs(from.x-targetEspLosCamX)<0.05
            &&Math.abs(from.y-targetEspLosCamY)<0.05
            &&Math.abs(from.z-targetEspLosCamZ)<0.05){
            return targetEspLosVisible;
        }
        double h=Math.max(0.4,entity.getBbHeight());
        boolean visible=isClipClear(mc,from,new Vec3(pos.x,pos.y+h*0.85,pos.z))
            ||isClipClear(mc,from,new Vec3(pos.x,pos.y+h*0.52,pos.z))
            ||isClipClear(mc,from,new Vec3(pos.x,pos.y+h*0.18,pos.z));
        targetEspLosTick=curTick;
        targetEspLosEntityId=id;
        targetEspLosCamX=from.x;
        targetEspLosCamY=from.y;
        targetEspLosCamZ=from.z;
        targetEspLosVisible=visible;
        return visible;
    }
    private static LivingEntity pickCrosshairTargetEsp(Minecraft mc,Settings.TargetEsp cfg,Vec3 camPos,double maxDistSq,float delta){
        Entity pick=mc.crosshairPickEntity;
        if(pick==null&&mc.hitResult instanceof EntityHitResult){
            pick=((EntityHitResult)mc.hitResult).getEntity();
        }
        if(pick instanceof LivingEntity){
            LivingEntity living=(LivingEntity)pick;
            if(isEligibleTargetEsp(mc,living,cfg)){
                Vec3 pos=living.getPosition(delta);
                if(pos.distanceToSqr(camPos)<=maxDistSq&&hasTargetEspLineOfSight(mc,camPos,living,pos)){
                    return living;
                }
            }
        }
        double reach=Math.max(3.5,Math.min(64.0,cfg.maxDistance));
        Vec3 eye=mc.player.getEyePosition(delta);
        Vec3 look=mc.player.getViewVector(delta);
        int curTick=mc.player.tickCount;
        int pickFlags=(cfg.players?1:0)|(cfg.mobs?2:0);
        if(curTick==targetEspPickTick&&targetEspPickLevel==mc.level&&pickFlags==targetEspPickFlags
            &&Math.abs(reach-targetEspPickReach)<1e-3
            &&Math.abs(eye.x-targetEspPickEyeX)<0.03&&Math.abs(eye.y-targetEspPickEyeY)<0.03&&Math.abs(eye.z-targetEspPickEyeZ)<0.03
            &&Math.abs(look.x-targetEspPickLookX)<0.008&&Math.abs(look.y-targetEspPickLookY)<0.008&&Math.abs(look.z-targetEspPickLookZ)<0.008){
            LivingEntity cached=targetEspPickCached;
            if(cached==null)return null;
            if(isEligibleTargetEsp(mc,cached,cfg)){
                Vec3 pos=cached.getPosition(delta);
                if(pos.distanceToSqr(camPos)<=maxDistSq&&hasTargetEspLineOfSight(mc,camPos,cached,pos)){
                    return cached;
                }
            }
        }
        Vec3 end=eye.add(look.x*reach,look.y*reach,look.z*reach);
        BlockHitResult blockHit=mc.level.clip(new ClipContext(eye,end,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,mc.player));
        if(blockHit!=null&&blockHit.getType()!=HitResult.Type.MISS){
            end=blockHit.getLocation();
        }
        double rayDistSq=eye.distanceToSqr(end);
        LivingEntity found=null;
        if(rayDistSq>=0.04){
            EntityHitResult hit=ProjectileUtil.getEntityHitResult(
                mc.player,eye,end,new AABB(eye,end).inflate(0.35),
                e->e instanceof LivingEntity&&isEligibleTargetEsp(mc,(LivingEntity)e,cfg),
                rayDistSq);
            if(hit!=null&&hit.getEntity() instanceof LivingEntity){
                LivingEntity living=(LivingEntity)hit.getEntity();
                Vec3 pos=living.getPosition(delta);
                if(pos.distanceToSqr(camPos)<=maxDistSq&&hasTargetEspLineOfSight(mc,camPos,living,pos)){
                    found=living;
                }
            }
        }
        targetEspPickTick=curTick;
        targetEspPickLevel=mc.level;
        targetEspPickEyeX=eye.x;targetEspPickEyeY=eye.y;targetEspPickEyeZ=eye.z;
        targetEspPickLookX=look.x;targetEspPickLookY=look.y;targetEspPickLookZ=look.z;
        targetEspPickReach=reach;
        targetEspPickFlags=pickFlags;
        targetEspPickCached=found;
        return found;
    }
    static LivingEntity resolveTargetEspEntity(Minecraft mc,Settings.TargetEsp cfg,double camX,double camY,double camZ,float delta){
        if(mc==null||mc.player==null||mc.level==null||cfg==null||!cfg.enabled)return null;
        Vec3 camPos=new Vec3(camX,camY,camZ);
        double maxDistSq=(double)cfg.maxDistance*(double)cfg.maxDistance;
        String trigger=cfg.trigger==null?"both":cfg.trigger;
        boolean allowAttack=!"crosshair".equals(trigger);
        boolean allowCrosshair=!"attack".equals(trigger);
        if(allowAttack&&targetEspAttacked!=null){
            LivingEntity e=targetEspAttacked;
            boolean expired=targetEspWorld!=mc.level||e.isRemoved()||!e.isAlive()
                ||(System.nanoTime()-targetEspAttackNanos)*1e-9>cfg.holdSeconds;
            if(expired){
                targetEspAttacked=null;
                targetEspAttackNanos=0L;
                targetEspWorld=null;
            }else if(isEligibleTargetEsp(mc,e,cfg)){
                Vec3 pos=e.getPosition(delta);
                if(pos.distanceToSqr(camPos)<=maxDistSq&&hasTargetEspLineOfSight(mc,camPos,e,pos)){
                    return e;
                }
            }
        }
        if(allowCrosshair){
            return pickCrosshairTargetEsp(mc,cfg,camPos,maxDistSq,delta);
        }
        return null;
    }
    public static boolean hasFullArmor(Player playerEntity){
        if(playerEntity==null)return false;
        for(int i=0;i<ARMOR.length;i++)if(playerEntity.getItemBySlot(ARMOR[i]).isEmpty())return false;
        return true;
    }
    public static boolean isInvisibleArmorPlayer(Entity entity){
        return entity instanceof Player&&entity.isAlive()&&!entity.isSpectator()&&entity.isInvisible()&&hasFullArmor((Player)entity);
    }
    public static boolean shouldForceShowNametag(LivingEntity entity){
        Minecraft mc=Minecraft.getInstance();Policy p=policy;
        if(mc.player==null||entity==null||!entity.isAlive()||entity.isSpectator())return false;
        if(entity==mc.player)return p.ownNametag&&!@@FOOD_HUD_HIDDEN@@&&!mc.options.getCameraType().isFirstPerson()&&!(@@SCREEN@@ instanceof AbstractContainerScreen);
        if(entity==mc.getCameraEntity())return false;
        return p.invisibleArmorNametag&&isInvisibleArmorPlayer(entity);
    }
    private static boolean hasPlayerLineOfSight(Minecraft mc,Vec3 from,Player p,Vec3 pos){
        if(mc.level==null||mc.player==null||from==null)return true;
        int curTick=mc.player==null?0:mc.player.tickCount;
        if(curTick!=losCacheTick||from.x!=losCamX||from.y!=losCamY||from.z!=losCamZ){
            losCache.clear();losCacheTick=curTick;losCamX=from.x;losCamY=from.y;losCamZ=from.z;
        }
        int id=p.getId();
        Boolean cached=losCache.get(id);
        if(cached!=null)return cached.booleanValue();
        double h=Math.max(0.4,p.getBbHeight());
        Vec3 head=new Vec3(pos.x,pos.y+h*0.85,pos.z);
        boolean visible=isClipClear(mc,from,head)||isClipClear(mc,from,new Vec3(pos.x,pos.y+h*0.52,pos.z));
        if(losCache.size()<128)losCache.put(id,visible);
        return visible;
    }
    private static boolean isClipClear(Minecraft mc,Vec3 from,Vec3 to){
        if(from.distanceToSqr(to)<0.04)return true;
        net.minecraft.world.phys.HitResult hit=mc.level.clip(new net.minecraft.world.level.ClipContext(from,to,net.minecraft.world.level.ClipContext.Block.VISUAL,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));
        return hit==null||hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }
    public static List<PlayerHealthView> playerHealths(float delta){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.player==null||mc.level==null)return Collections.emptyList();
        Settings.Nametags cfg=runtime.settings().nametags;
        if(FeaturePolicy.isBlocked("nametags")||FeaturePolicy.isBlocked("nametags.health")||cfg==null||!cfg.enabled||!cfg.showHealth)return Collections.emptyList();
        @@CAMERA_POS_SETUP@@
        double maxDistSq=(double)cfg.maxDistance*(double)cfg.maxDistance;
        long nowMs=System.nanoTime()/1000000L;
        List<PlayerHealthView> list=new ArrayList<PlayerHealthView>();
        boolean allowInvis=!FeaturePolicy.isBlocked("nametags.invisibles")&&cfg.showInvisible;
        for(Player p:mc.level.players()){
            if(p==null||p==mc.player||!p.isAlive()||p.isSpectator())continue;
            boolean invis=p.isInvisible();
            if(invis&&!allowInvis)continue;
            if(distanceSquared(p,mc.player)>maxDistSq)continue;
            Vec3 pos=p.getPosition(delta);
            if(!hasPlayerLineOfSight(mc,camPos,p,pos))continue;
            float hp=Math.max(0f,p.getHealth()),maxHp=Math.max(1f,p.getMaxHealth()),abs=Math.max(0f,p.getAbsorptionAmount());
            Long until=enchantedAppleUntil.get(p.getUUID());
            boolean recentEnchanted=until!=null&&until>nowMs;
            boolean enchanted=abs>4.0f||recentEnchanted||(p.hasEffect(@@RESISTANCE_EFFECT@@)&&p.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE));
            list.add(new PlayerHealthView(p.getId(),pos.x,pos.y,pos.z,p.getBbHeight(),hp,maxHp,abs,invis,enchanted));
        }
        return list;
    }
    public static void onEntityEvent(Entity entity,byte eventId){
        if(entity instanceof LivingEntity){
            ReplayBridge.onCombatEvent(eventId,(LivingEntity)entity);
            ClientRuntime rt=ClientRuntime.get();
            if(rt!=null&&!FeaturePolicy.isBlocked("targetEsp")&&rt.settings().targetEsp!=null&&rt.settings().targetEsp.enabled){
                if(eventId==35){
                    CustomModelBridge.onTargetEspTotemPop(entity.getId(),rt.settings().targetEsp);
                }else if(eventId==3){
                    CustomModelBridge.onTargetEspDeath(entity.getId(),rt.settings().targetEsp);
                }
            }
            if(eventId==3&&rt!=null){
                onKillEffectEntityDeath((LivingEntity)entity,rt);
            }
        }
        if(!(entity instanceof Player))return;
        UUID uuid=entity.getUUID();
        if(eventId==35){
            Integer prev=totemPops.get(uuid);
            totemPops.put(uuid,prev==null?1:prev.intValue()+1);
            totemLastPopMs.put(uuid,System.nanoTime()/1000000L);
        }else if(eventId==3){
            ClientRuntime runtime=ClientRuntime.get();
            if(runtime==null||runtime.settings().nametags==null||runtime.settings().nametags.totemResetOnDeath){
                totemPops.remove(uuid);
                totemLastPopMs.remove(uuid);
            }
        }
    }
    public static List<TotemCounterView> totemCounters(float delta){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.player==null||mc.level==null)return Collections.emptyList();
        Settings.Nametags cfg=runtime.settings().nametags;
        if(FeaturePolicy.isBlocked("nametags")||FeaturePolicy.isBlocked("nametags.totems")||cfg==null||!cfg.enabled||!cfg.showTotems)return Collections.emptyList();
        if(!cfg.totemShowZero&&totemPops.isEmpty())return Collections.emptyList();
        @@CAMERA_POS_SETUP@@
        double maxDistSq=(double)cfg.maxDistance*(double)cfg.maxDistance;
        long nowMs=System.nanoTime()/1000000L;
        List<TotemCounterView> list=new ArrayList<TotemCounterView>();
        boolean allowInvis=!FeaturePolicy.isBlocked("nametags.invisibles")&&cfg.showInvisible;
        for(Player p:mc.level.players()){
            if(p==null||p==mc.player||!p.isAlive()||p.isSpectator())continue;
            boolean invis=p.isInvisible();
            if(invis&&!allowInvis)continue;
            Integer count=totemPops.get(p.getUUID());
            int pops=count==null?0:count.intValue();
            if(pops<=0&&!cfg.totemShowZero)continue;
            if(distanceSquared(p,mc.player)>maxDistSq)continue;
            Vec3 pos=p.getPosition(delta);
            if(!hasPlayerLineOfSight(mc,camPos,p,pos))continue;
            Long lastMs=totemLastPopMs.get(p.getUUID());
            float sinceSec=lastMs==null?999f:Math.max(0f,(nowMs-lastMs.longValue())/1000f);
            list.add(new TotemCounterView(p.getId(),pos.x,pos.y,pos.z,p.getBbHeight(),pops,sinceSec,invis));
        }
        return list;
    }
    public static List<PlayerPingView> playerPings(float delta){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.player==null||mc.level==null||mc.getConnection()==null)return Collections.emptyList();
        Settings.Nametags cfg=runtime.settings().nametags;
        if(!dev.nightclient.runtime.TabPingLogic.isWorldActive(cfg))return Collections.emptyList();
        @@CAMERA_POS_SETUP@@
        double maxDistSq=(double)cfg.maxDistance*(double)cfg.maxDistance;
        List<PlayerPingView> list=new ArrayList<PlayerPingView>();
        boolean allowInvis=!FeaturePolicy.isBlocked("nametags.invisibles")&&cfg.showInvisible;
        for(Player p:mc.level.players()){
            if(p==null||!p.isAlive()||p.isSpectator())continue;
            boolean self=p==mc.player;
            if(self&&(!cfg.pingShowSelf||mc.options.getCameraType().isFirstPerson()))continue;
            boolean invis=p.isInvisible();
            if(invis&&!self&&!allowInvis)continue;
            if(!self&&distanceSquared(p,mc.player)>maxDistSq)continue;
            net.minecraft.client.multiplayer.PlayerInfo info=mc.getConnection().getPlayerInfo(p.getUUID());
            if(info==null)continue;
            Vec3 pos=p.getPosition(delta);
            if(!self&&!hasPlayerLineOfSight(mc,camPos,p,pos))continue;
            list.add(new PlayerPingView(p.getId(),pos.x,pos.y,pos.z,p.getBbHeight(),Math.max(0,info.getLatency()),invis,self));
        }
        return list;
    }
    public static boolean isTabPingActive(){
        ClientRuntime runtime=ClientRuntime.get();
        return runtime!=null&&dev.nightclient.runtime.TabPingLogic.isTabActive(runtime.settings().nametags);
    }
    public static int tabPingReserveWidth(int original){
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null)return original;
        Settings.Nametags cfg=runtime.settings().nametags;
        if(!dev.nightclient.runtime.TabPingLogic.isTabActive(cfg))return original;
        Minecraft mc=Minecraft.getInstance();
        if(mc.font==null||mc.getConnection()==null)return original;
        int maxW=0;
        int seen=0;
        for(net.minecraft.client.multiplayer.PlayerInfo info:@@TAB_ONLINE_PLAYERS@@){
            if(info==null)continue;
            int lat=info.getLatency();
            if(lat<0)continue;
            int w=mc.font.width(dev.nightclient.runtime.TabPingLogic.formatLabel(lat));
            if(w>maxW)maxW=w;
            if(++seen>=120)break;
        }
        if(maxW==0)maxW=mc.font.width("99ms");
        return dev.nightclient.runtime.TabPingLogic.reserveColumnWidth(cfg,original,maxW);
    }
    public static boolean renderTabPing(@@CONTEXT@@ graphics,int slotWidth,int x,int y,net.minecraft.client.multiplayer.PlayerInfo info){
        if(graphics==null||info==null)return false;
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null)return false;
        Settings.Nametags cfg=runtime.settings().nametags;
        if(!dev.nightclient.runtime.TabPingLogic.isTabActive(cfg))return false;
        int ping=info.getLatency();
        if(ping<0)return false;
        Minecraft mc=Minecraft.getInstance();
        if(mc.font==null)return false;
        String label=dev.nightclient.runtime.TabPingLogic.formatLabel(ping);
        int color=dev.nightclient.runtime.TabPingLogic.colorFor(ping,cfg.pingColored);
        int textW=mc.font.width(label);
        int drawX=dev.nightclient.runtime.TabPingLogic.computeTextX(x,slotWidth,textW,cfg.pingTabKeepBars);
        @@TAB_PING_DRAW_TEXT@@
        return !cfg.pingTabKeepBars;
    }
    private static TargetView cachedLocalPlayer;
    private static int cachedLocalId = -1;
    private static String cachedLocalUuid = "", cachedLocalNick = "", cachedLocalSkin = "";
    private static float cachedLocalHp = Float.NaN, cachedLocalMaxHp = Float.NaN, cachedLocalAbs = Float.NaN;
    public static TargetView localPlayer(float delta){
        Minecraft mc=Minecraft.getInstance();if(mc.player==null){cachedLocalPlayer=null;return null;}
        int id=mc.player.getId();
        String uuid=mc.player.getUUID().toString();
        String nick=FeatureBridge.ownNickname();
        String skin=@@LOCAL_PLAYER_SKIN@@;
        float hp=mc.player.getHealth(),maxHp=mc.player.getMaxHealth(),abs=mc.player.getAbsorptionAmount();
        TargetView cur=cachedLocalPlayer;
        if(cur!=null && cachedLocalId==id && Float.compare(cachedLocalHp,hp)==0 && Float.compare(cachedLocalMaxHp,maxHp)==0 && Float.compare(cachedLocalAbs,abs)==0 && uuid.equals(cachedLocalUuid) && nick.equals(cachedLocalNick) && skin.equals(cachedLocalSkin))return cur;
        cachedLocalId=id;cachedLocalUuid=uuid;cachedLocalNick=nick;cachedLocalSkin=skin;cachedLocalHp=hp;cachedLocalMaxHp=maxHp;cachedLocalAbs=abs;
        cur=new TargetView(id,uuid,nick,hp,maxHp,abs,0,true,skin,Collections.<InventorySlot>emptyList());
        cachedLocalPlayer=cur;
        return cur;
    }
    private static final EquipmentSlot[] TARGET_SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    public static TargetView target(float delta){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        boolean zako=runtime!=null&&"zakohp".equals(runtime.settings().target.style);
        if(FeaturePolicy.isBlocked("target")||runtime==null||!runtime.settings().target.enabled||mc.player==null||world!=mc.level||attacked==null||(!(zako&&attacked instanceof Player)&&(@@ENTITY_REMOVED@@||!attacked.isAlive()))||(System.nanoTime()-attackNanos)*1e-9>(zako?10:runtime.settings().target.displaySeconds)){attacked=null;return null;}
        if(zako&&(runtime.settings().skin==null||!runtime.settings().skin.enabled)){
            return new TargetView(attacked.getId(),"","",attacked.getHealth(),attacked.getMaxHealth(),attacked.getAbsorptionAmount(),0f,attacked instanceof Player,"",Collections.<InventorySlot>emptyList());
        }
        List<InventorySlot> gear=new ArrayList<InventorySlot>(TARGET_SLOTS.length);
        for(int i=0;i<TARGET_SLOTS.length;i++){ItemStack stack=attacked.getItemBySlot(TARGET_SLOTS[i]);gear.add(new InventorySlot(200+i,itemId(stack),stack.getHoverName().getString(),stack.getCount(),stack.getDamageValue(),stack.getMaxDamage(),stack.isEnchanted()));}
        String skin=attacked instanceof net.minecraft.client.player.AbstractClientPlayer?@@TARGET_SKIN@@:"";
        String targetName=formattedText(attacked.getDisplayName());
        if(targetName.isEmpty())targetName=attacked.getDisplayName().getString();
        float distance=Math.round((float)Math.sqrt(distanceSquared(attacked,mc.player))*10f)/10f;
        return new TargetView(attacked.getId(),attacked.getUUID().toString(),targetName,attacked.getHealth(),attacked.getMaxHealth(),attacked.getAbsorptionAmount(),distance,attacked instanceof Player,skin,gear);
    }
    public static String fixCommand(String command,Runnable replayAction){
        if(!replayingPendingLeave)clearChatDraft();
        if(BenchmarkDirector.handleCommand(command))return "";
        ClientRuntime runtime=ClientRuntime.get();
        if(shouldBlockCommand(command,replayAction))return "";
        if(runtime!=null&&command!=null&&!command.isEmpty()){
            runtime.recordOutgoingChat(command);
        }
        if(runtime==null||command==null||!(command.startsWith("/")||command.startsWith(".")))return command;
        Settings.TapeMouse tapeCfg=runtime.settings().tapeMouse;
        boolean wasTape=tapeCfg!=null&&tapeCfg.enabled;
        String prevTapeAct=wasTape?tapeCfg.action:null;
        String prevTapeCustom=wasTape?tapeCfg.customKey:null;
        int prevTapeDelay=wasTape?tapeCfg.delayTicks:0;
        String result=runtime.fixCommand(command);
        if(result!=null&&!result.isEmpty()&&!result.equals(command)){
            runtime.recordOutgoingChat(result);
        }
        Settings.TapeMouse afterTape=runtime.settings().tapeMouse;
        if(wasTape&&(afterTape==null||!afterTape.enabled
            ||!java.util.Objects.equals(prevTapeAct,afterTape.action)
            ||!java.util.Objects.equals(prevTapeCustom,afterTape.customKey)
            ||(prevTapeDelay<=0)!=(afterTape.delayTicks<=0))){
            releaseTapeMouseKeys(Minecraft.getInstance());
        }
        return result;
    }
    private static boolean isSensitiveHistoryCommand(String trimmed,Settings.Protect protect){
        if(trimmed==null||trimmed.isEmpty()||trimmed.charAt(0)!='/')return false;
        if(matchesSensitiveHistoryCommand(trimmed,protect))return true;
        String normalized=dev.nightclient.config.CommandLayoutFix.fix(trimmed);
        return normalized!=null&&!normalized.equals(trimmed)&&matchesSensitiveHistoryCommand(normalized,protect);
    }
    private static boolean matchesSensitiveHistoryCommand(String trimmed,Settings.Protect protect){
        int end=1;
        while(end<trimmed.length()&&!Character.isWhitespace(trimmed.charAt(end)))end++;
        if(end<=1)return false;
        String head=trimmed.substring(1,end);
        int colon=head.lastIndexOf(':');
        String name=colon>=0?head.substring(colon+1):head;
        if(name.isEmpty())return false;
        String lower=name.toLowerCase(Locale.ROOT);
        if("login".equals(lower)||"l".equals(lower)||"reg".equals(lower)||"register".equals(lower)
            ||"changepass".equals(lower)||"changepassword".equals(lower)||"cp".equals(lower)
            ||"auth".equals(lower)||"2fa".equals(lower)||"pin".equals(lower)){
            return true;
        }
        if(protect!=null&&protect.aliases!=null){
            for(String alias:protect.aliases){
                if(alias==null||alias.isEmpty())continue;
                String a=alias.trim();
                if(a.startsWith("/"))a=a.substring(1);
                if(a.isEmpty())continue;
                int aColon=a.lastIndexOf(':');
                String aName=aColon>=0?a.substring(aColon+1):a;
                if(head.equalsIgnoreCase(a)||name.equalsIgnoreCase(a)||(!aName.isEmpty()&&name.equalsIgnoreCase(aName)))return true;
            }
        }
        String masked=dev.nightclient.config.DisplayProtection.maskPasswordInput(trimmed,protect);
        return masked!=null&&!masked.equals(trimmed);
    }
    public static void addRecentChat(String text){
        if(text==null)return;
        String trimmed=text.trim();
        if(trimmed.isEmpty())return;
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime!=null&&!FeaturePolicy.isBlocked("protect")&&runtime.settings().protect!=null
            &&runtime.settings().protect.enabled&&runtime.settings().protect.maskPasswords
            &&isSensitiveHistoryCommand(trimmed,runtime.settings().protect))return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.gui==null)return;
        try{@@CHAT_COMPONENT@@.addRecentChat(trimmed);}catch(Throwable ignored){}
    }
    public static void onTabHeader(net.minecraft.network.chat.Component header){
        if(header==null){lastTabHeader="";return;}
        String raw=header.getString();
        lastTabHeader=dev.nightclient.api.FormattedText.stripFormatting(raw).trim();
    }
    public static boolean isInLobby(){
        String header=lastTabHeader;
        if(header!=null&&!header.isEmpty()){
            String lower=header.toLowerCase(Locale.ROOT);
            if(lower.contains("лобби")||lower.contains("lobby"))return true;
        }
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.player==null||mc.level==null)return false;
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        for(int i=0;i<9;i++){
            ItemStack s=inv.getItem(i);
            if(s.isEmpty())continue;
            String joined=(s.getHoverName().getString()+" "+readLore(s)).toLowerCase(Locale.ROOT);
            if(joined.contains("выбор режима")||joined.contains("выбрать режим")||joined.contains("выбор сервера"))return true;
        }
        return false;
    }
    public static boolean noHurtCam(){return policy.noHurtCam;}
    public static HumanoidArm mainLeftArm(Object entity){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.player==null||entity!=mc.player)return null;
        Settings s=runtime.settings();
        if(FeaturePolicy.isBlocked("tweaksy.mainLeftFix")||s==null||s.tweaksy==null||!s.tweaksy.enabled||s.tweaksy.mainLeftFix==null||!s.tweaksy.mainLeftFix.enabled)return null;
        return @@MAIN_HAND_GET@@;
    }
    public static boolean scroll(double amount){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.player==null||!(@@SCREEN@@ instanceof AbstractContainerScreen))return false;
        Settings.ItemScroller cfg=runtime.settings().itemScroller;
        if(!ItemScrollerLogic.canScroll(cfg,amount))return false;
        ContainerFeatureAccessor screen=(ContainerFeatureAccessor)(Object)@@SCREEN@@;Slot slot=screen.nightclient$hoveredSlot();
        if(slot==null||!slot.isActive()||!slot.hasItem()||!slot.mayPickup(mc.player)||!@@CARRIED@@.isEmpty())return false;
        long now=System.nanoTime();if(!ItemScrollerLogic.cooldownElapsed(lastScrollNanos,now,cfg.cooldownMs))return true;
        lastScrollNanos=now;
        if(ItemScrollerLogic.wheelMovesMatching(cfg))return bulk(screen,slot,false,cfg.matchNbt);
        screen.nightclient$quickMove(slot,slot.index,0,@@CLICK_TYPE@@.QUICK_MOVE);return true;
    }
    private static boolean bulkDrag,bulkDropHeld;
    private static boolean sameStack(ItemStack a,ItemStack b){
        if(@@STACK_MATCH@@)return true;
        if(a.getItem()!=b.getItem())return false;
        net.minecraft.core.component.DataComponentMap x=a.getComponents(),y=b.getComponents();
        if(x.size()!=y.size())return false;
        for(net.minecraft.core.component.TypedDataComponent<?> typed:x)if(!java.util.Objects.equals(typed.value(),y.get(typed.type())))return false;
        return true;
    }
    private static boolean matchesStack(ItemStack a,ItemStack b,boolean matchNbt){
        if(a.isEmpty()||b.isEmpty())return false;
        return matchNbt?sameStack(a,b):a.getItem()==b.getItem();
    }
    private static boolean textFocused(net.minecraft.client.gui.components.events.GuiEventListener node,int depth){
        if(node==null||depth>8)return false;
        if(node instanceof net.minecraft.client.gui.components.EditBox)return ((net.minecraft.client.gui.components.EditBox)node).isFocused()&&((net.minecraft.client.gui.components.EditBox)node).isActive();
        if(node instanceof net.minecraft.client.gui.components.events.ContainerEventHandler){int count=0;for(net.minecraft.client.gui.components.events.GuiEventListener child:((net.minecraft.client.gui.components.events.ContainerEventHandler)node).children()){if(++count>128)break;if(textFocused(child,depth+1))return true;}}
        return false;
    }

    private static boolean bulk(ContainerFeatureAccessor screen,Slot hovered,boolean drop,boolean matchNbt){
        Minecraft mc=Minecraft.getInstance();
        if(hovered==null||!hovered.isActive()||!hovered.hasItem()||!hovered.mayPickup(mc.player)||!@@CARRIED@@.isEmpty())return false;
        return bulkMatching(screen,hovered,hovered.getItem().copy(),drop,matchNbt);
    }
    private static boolean bulkMatching(ContainerFeatureAccessor screen,Slot hovered,ItemStack selected,boolean drop,boolean matchNbt){
        Minecraft mc=Minecraft.getInstance();
        if(hovered==null||!hovered.isActive()||selected==null||selected.isEmpty())return false;
        List<Slot> slots=new ArrayList<Slot>();
        for(Slot slot:screen.nightclient$menu().slots)if(slot.container==hovered.container&&slot.isActive()&&slot.hasItem()&&slot.mayPickup(mc.player)&&matchesStack(selected,slot.getItem(),matchNbt))slots.add(slot);
        for(Slot slot:slots)if(slot.hasItem()&&matchesStack(selected,slot.getItem(),matchNbt))screen.nightclient$quickMove(slot,slot.index,drop?1:0,drop?@@CLICK_TYPE@@.THROW:@@CLICK_TYPE@@.QUICK_MOVE);
        return !slots.isEmpty();
    }
    private static boolean shiftPlace(ContainerFeatureAccessor screen,Slot hovered,ItemStack selected,boolean matchNbt){
        Minecraft mc=Minecraft.getInstance();
        if(hovered==null||!hovered.isActive()||hovered.hasItem()||selected==null||selected.isEmpty()||!hovered.mayPlace(selected))return false;
        screen.nightclient$quickMove(hovered,hovered.index,0,@@CLICK_TYPE@@.PICKUP);
        List<Slot> slots=new ArrayList<Slot>();
        for(Slot slot:screen.nightclient$menu().slots)if(slot.container!=hovered.container&&slot.isActive()&&slot.hasItem()&&slot.mayPickup(mc.player)&&slot.mayPlace(selected)&&matchesStack(selected,slot.getItem(),matchNbt))slots.add(slot);
        for(Slot slot:slots)if(slot.hasItem()&&matchesStack(selected,slot.getItem(),matchNbt))screen.nightclient$quickMove(slot,slot.index,0,@@CLICK_TYPE@@.QUICK_MOVE);
        return true;
    }
    public static boolean click(Object current,int button,double x,double y,boolean shift,boolean control){
        releaseDrag();Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("itemScroller")||runtime==null||!runtime.settings().itemScroller.enabled||mc.player==null||button!=0||!shift)return false;
        Settings.ItemScroller cfg=runtime.settings().itemScroller;
        ContainerFeatureAccessor screen=(ContainerFeatureAccessor)current;
        if(control){
            if(!ItemScrollerLogic.canMoveMatching(cfg))return false;
            boolean used=bulk(screen,slotAt(screen,x,y),false,cfg.matchNbt);
            if(used){gestureScreen=current;bulkDrag=true;}
            return used;
        }
        if(!@@CARRIED@@.isEmpty()){
            if(!ItemScrollerLogic.canShiftPlace(cfg))return false;
            boolean used=shiftPlace(screen,slotAt(screen,x,y),@@CARRIED@@.copy(),cfg.matchNbt);
            if(used){gestureScreen=current;bulkDrag=true;}
            return used;
        }
        beginDrag(current,button,x,y,shift);return false;
    }
    public static boolean dropMatching(int action,boolean shift,boolean control){
        if(action==0){boolean used=bulkDropHeld;bulkDropHeld=false;return used;}
        if(action==2)return bulkDropHeld;
        bulkDropHeld=false;
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(action!=1||!shift||!control||runtime==null||mc.player==null||!(@@SCREEN@@ instanceof AbstractContainerScreen)||textFocused((net.minecraft.client.gui.components.events.GuiEventListener)@@SCREEN@@,0))return false;
        Settings.ItemScroller cfg=runtime.settings().itemScroller;
        if(!ItemScrollerLogic.canDropMatching(cfg))return false;
        ContainerFeatureAccessor screen=(ContainerFeatureAccessor)(Object)@@SCREEN@@;
        Slot hovered=screen.nightclient$hoveredSlot();
        if(hovered==null||!hovered.isActive()||!hovered.hasItem())hovered=slotAt(screen,mc.mouseHandler.xpos()*mc.getWindow().getGuiScaledWidth()/Math.max(1,mc.getWindow().getScreenWidth()),mc.mouseHandler.ypos()*mc.getWindow().getGuiScaledHeight()/Math.max(1,mc.getWindow().getScreenHeight()));
        bulkDropHeld=bulk(screen,hovered,true,cfg.matchNbt);return bulkDropHeld;
    }
    private static Slot slotAt(ContainerFeatureAccessor screen,double x,double y){
        for(Slot slot:screen.nightclient$menu().slots)if(slot.isActive()&&screen.nightclient$isHovering(slot,x,y))return slot;
        return null;
    }

    public static boolean drag(Object current,int button,double x,double y,boolean shift){
        if(bulkDrag&&gestureScreen==current&&button==0)return true;
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.player==null||button!=0||!shift||!ItemScrollerLogic.canDragMove(runtime.settings().itemScroller)){releaseDrag();return false;}
        Settings.ItemScroller cfg=runtime.settings().itemScroller;
        ContainerFeatureAccessor screen=(ContainerFeatureAccessor)current;Slot slot=slotAt(screen,x,y);
        if(!@@CARRIED@@.isEmpty()||slot==null||!slot.hasItem()||!slot.mayPickup(mc.player))return false;
        if(gestureScreen!=current){gestureScreen=current;gestureItem=ItemStack.EMPTY;dragged.clear();lastDragNanos=0L;}
        if(cfg.dragOnlyMatching){
            if(gestureItem.isEmpty())gestureItem=slot.getItem().copy();
            else if(!matchesStack(gestureItem,slot.getItem(),cfg.matchNbt))return true;
        }
        if(dragged.contains(slot.index))return true;
        if(cfg.dragCooldownMs>0){
            long now=System.nanoTime();
            if(!ItemScrollerLogic.cooldownElapsed(lastDragNanos,now,cfg.dragCooldownMs))return true;
            lastDragNanos=now;
        }
        dragged.add(slot.index);
        screen.nightclient$quickMove(slot,slot.index,0,@@CLICK_TYPE@@.QUICK_MOVE);return true;
    }
    public static void beginDrag(Object current,int button,double x,double y,boolean shift){
        releaseDrag();Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.player==null||button!=0||!shift||!ItemScrollerLogic.canDragMove(runtime.settings().itemScroller))return;
        ContainerFeatureAccessor screen=(ContainerFeatureAccessor)current;Slot slot=slotAt(screen,x,y);
        if(slot==null||!slot.hasItem()||!slot.mayPickup(mc.player)||!@@CARRIED@@.isEmpty())return;
        gestureScreen=current;gestureItem=slot.getItem().copy();dragged.add(slot.index);lastDragNanos=System.nanoTime();
    }

    public static boolean drag(Object current,int button){Minecraft mc=Minecraft.getInstance();ContainerFeatureAccessor screen=(ContainerFeatureAccessor)current;Slot slot=screen.nightclient$hoveredSlot();if(slot==null)return false;return drag(current,button,@@SLOT_SCREEN_X@@,@@SLOT_SCREEN_Y@@,@@SHIFT_DOWN@@);}
    public static void beginDrag(Object current,int button){Minecraft mc=Minecraft.getInstance();ContainerFeatureAccessor screen=(ContainerFeatureAccessor)current;Slot slot=screen.nightclient$hoveredSlot();if(slot!=null)beginDrag(current,button,@@SLOT_SCREEN_X@@,@@SLOT_SCREEN_Y@@,@@SHIFT_DOWN@@);}
    public static boolean fireVisible(){Minecraft mc=Minecraft.getInstance();return mc.player!=null&&mc.player.isOnFire()&&!mc.player.isSpectator()&&mc.options.getCameraType().isFirstPerson();}
    public static boolean releaseDrag(){boolean consumed=bulkDrag;bulkDrag=false;gestureScreen=null;gestureItem=ItemStack.EMPTY;dragged.clear();lastDragNanos=0L;return consumed;}
    public static boolean boxEligible(Entity entity,Policy p){
        if(entity==null||!entity.isAlive())return false;
        if(entity instanceof Player){
            if(entity.isInvisible()){if(!(p.invisibleArmorHitbox&&isInvisibleArmorPlayer(entity)))return false;}
            else if(!((p.hitbox||p.hitboxFill)&&p.players))return false;
        }else{
            if(!(p.hitbox||p.hitboxFill))return false;
            if(entity instanceof ItemEntity){if(!p.items)return false;}
            else if(!(entity instanceof LivingEntity&&p.mobs))return false;
            if(entity.isInvisible())return false;
        }
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||(entity==mc.getCameraEntity()&&mc.options.getCameraType().isFirstPerson()))return false;
        double range=p.range;
        return distanceSquared(entity,mc.player)<=range*range;
    }
    public static boolean boxOutline(Entity entity,Policy p){
        return p.hitbox||(p.invisibleArmorHitbox&&isInvisibleArmorPlayer(entity));
    }
    private static double distanceSquared(Entity a,Entity b){double dx=a.getX()-b.getX(),dy=a.getY()-b.getY(),dz=a.getZ()-b.getZ();return dx*dx+dy*dy+dz*dz;}
    private static int boxFill(Entity entity,Policy p){return p.hitboxFill&&entity instanceof LivingEntity&&((LivingEntity)entity).hurtTime>0?p.hurtColor:0;}
    static boolean isBoxVisible(dev.nightclient.renderer.WorldRibbon.View view,AABB box,Vec3 eye,Vec3 end,float width){
        double minX=box.minX,minY=box.minY,minZ=box.minZ;
        double maxX=box.maxX,maxY=box.maxY,maxZ=box.maxZ;
        if(eye!=null&&end!=null){
            if(eye.x<minX)minX=eye.x;else if(eye.x>maxX)maxX=eye.x;
            if(eye.y<minY)minY=eye.y;else if(eye.y>maxY)maxY=eye.y;
            if(eye.z<minZ)minZ=eye.z;else if(eye.z>maxZ)maxZ=eye.z;
            if(end.x<minX)minX=end.x;else if(end.x>maxX)maxX=end.x;
            if(end.y<minY)minY=end.y;else if(end.y>maxY)maxY=end.y;
            if(end.z<minZ)minZ=end.z;else if(end.z>maxZ)maxZ=end.z;
        }
        double cx=(minX+maxX)*0.5,cy=(minY+maxY)*0.5,cz=(minZ+maxZ)*0.5;
        double hx=(maxX-minX)*0.5,hy=(maxY-minY)*0.5,hz=(maxZ-minZ)*0.5;
        double radius=Math.sqrt(hx*hx+hy*hy+hz*hz);
        double[] proj=BOX_PROJ_SCRATCH;
        view.project(cx,cy,cz,proj);
        double fwd=proj[2];
        if(fwd+radius<=0.06)return false;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.getWindow()==null)return true;
        int sw=mc.getWindow().getWidth(),sh=mc.getWindow().getHeight();
        if(sw<=0||sh<=0)return true;
        double margin=Math.max(24.0,width*2.0+16.0);
        if(fwd>0.06&&proj[0]>=-margin&&proj[0]<=sw+margin&&proj[1]>=-margin&&proj[1]<=sh+margin)return true;
        if(fwd-radius<=0.06)return true;
        boolean allLeft=true,allRight=true,allTop=true,allBottom=true;
        for(int c=0;c<8;c++){
            double px=(c&1)==0?minX:maxX;
            double py=(c&2)==0?minY:maxY;
            double pz=(c&4)==0?minZ:maxZ;
            view.project(px,py,pz,proj);
            if(proj[2]<=0.06)return true;
            double sx=proj[0],sy=proj[1];
            if(sx>=-margin)allLeft=false;
            if(sx<=sw+margin)allRight=false;
            if(sy>=-margin)allTop=false;
            if(sy<=sh+margin)allBottom=false;
            if(!allLeft&&!allRight&&!allTop&&!allBottom)return true;
        }
        return !(allLeft||allRight||allTop||allBottom);
    }
    static void drawBox(dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,AABB b,boolean stroke,int color,int fill,float width){
        double minX=b.minX,minY=b.minY,minZ=b.minZ,maxX=b.maxX,maxY=b.maxY,maxZ=b.maxZ;
        if(view!=null){
            double cx=(minX+maxX)*0.5,cy=(minY+maxY)*0.5,cz=(minZ+maxZ)*0.5;
            double bound=0.5*((maxX-minX)+(maxY-minY)+(maxZ-minZ));
            if(view.forward(cx,cy,cz)+bound<=0.06)return;
        }
        if((fill>>>24)!=0){
            out.quad(minX,minY,minZ,minX,maxY,minZ,maxX,maxY,minZ,maxX,minY,minZ,fill);
            out.quad(minX,minY,maxZ,maxX,minY,maxZ,maxX,maxY,maxZ,minX,maxY,maxZ,fill);
            out.quad(minX,minY,minZ,minX,minY,maxZ,minX,maxY,maxZ,minX,maxY,minZ,fill);
            out.quad(maxX,minY,minZ,maxX,maxY,minZ,maxX,maxY,maxZ,maxX,minY,maxZ,fill);
            out.quad(minX,maxY,minZ,minX,maxY,maxZ,maxX,maxY,maxZ,maxX,maxY,minZ,fill);
            out.quad(minX,minY,minZ,maxX,minY,minZ,maxX,minY,maxZ,minX,minY,maxZ,fill);
        }
        if(!stroke||(color>>>24)==0)return;
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,minY,minZ,maxX,minY,minZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,minY,maxZ,maxX,minY,maxZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,maxY,minZ,maxX,maxY,minZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,maxY,maxZ,maxX,maxY,maxZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,minY,minZ,minX,maxY,minZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,minY,maxZ,minX,maxY,maxZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,maxX,minY,minZ,maxX,maxY,minZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,maxX,minY,maxZ,maxX,maxY,maxZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,minY,minZ,minX,minY,maxZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,minX,maxY,minZ,minX,maxY,maxZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,maxX,minY,minZ,maxX,minY,maxZ,width,color);
        dev.nightclient.renderer.WorldRibbon.line(out,view,maxX,maxY,minZ,maxX,maxY,maxZ,width,color);
    }
    @@HITBOX_BUFFER_ACQUIRE@@
    public static dev.nightclient.renderer.WorldRibbon.View cameraView(int width,int height){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null)return null;
        @@CAMERA_VIEW_SETUP@@
        return view;
    }
    public static double[] playerPosition(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null)return null;
        return new double[]{mc.player.getX(),mc.player.getY(),mc.player.getZ()};
    }
    public static String currentDimension(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null)return "";
        return @@DIMENSION@@;
    }
    private static String rawSpawnKey(Minecraft mc){
        if(mc==null||mc.level==null||mc.level.getLevelData()==null)return "";
        try{@@WORLD_SPAWN_KEY@@}catch(Throwable ignored){return "";}
    }
    private static String lockedSpawnKey(Minecraft mc){
        if(mc==null||mc.level==null)return "";
        if(spawnLockedLevel!=mc.level){
            spawnLockedLevel=mc.level;
            spawnLockedKey="";
        }
        if(spawnLockedKey.isEmpty()||"0_0_0".equals(spawnLockedKey)){
            String current=rawSpawnKey(mc);
            if(current!=null&&!current.isEmpty())spawnLockedKey=current;
        }
        return spawnLockedKey;
    }
    private static long currentBiomeZoomSeed(Minecraft mc){
        if(mc==null||mc.level==null)return 0L;
        try{
            net.minecraft.world.level.biome.BiomeManager bm=mc.level.getBiomeManager();
            if(bm!=null)return ((dev.nightclient.platform.mixin.BiomeManagerAccessor)(Object)bm).nightclient$biomeZoomSeed();
        }catch(Throwable ignored){}
        return 0L;
    }
    private static String sanitizeWorldSlug(String raw){
        if(raw==null)return "";
        String trimmed=raw.trim();
        if(trimmed.isEmpty())return "";
        StringBuilder slug=new StringBuilder();
        boolean lossless=true;
        for(int i=0;i<trimmed.length();i++){
            char c=trimmed.charAt(i);
            if((c>='a'&&c<='z')||(c>='0'&&c<='9')||c=='_'||c=='.'||c=='-'){
                slug.append(c);
            }else if(c>='A'&&c<='Z'){
                slug.append((char)(c+32));
            }else if(Character.isWhitespace(c)){
                if(slug.length()>0&&slug.charAt(slug.length()-1)!='_')slug.append('_');
                lossless=false;
            }else{
                lossless=false;
            }
        }
        String base=slug.toString();
        if(base.length()>48)base=base.substring(0,48);
        if(lossless&&!base.isEmpty())return base;
        int hash=0x811c9dc5;
        for(int i=0;i<trimmed.length();i++){
            hash^=trimmed.charAt(i);
            hash*=0x01000193;
        }
        String hex=String.format(Locale.ROOT,"%08x",hash);
        return (base.isEmpty()?"w":base)+"_"+hex;
    }
    private static String normalizeServerHost(String ip){
        if(ip==null)return "";
        String host=ip.trim().toLowerCase(Locale.ROOT);
        if(host.endsWith(":25565"))host=host.substring(0,host.length()-6);
        while(host.endsWith("."))host=host.substring(0,host.length()-1);
        StringBuilder clean=new StringBuilder();
        for(int i=0;i<host.length();i++){
            char c=host.charAt(i);
            if((c>='a'&&c<='z')||(c>='0'&&c<='9')||c=='.'||c=='-'||c=='_'||c==':')clean.append(c);
        }
        return clean.toString();
    }
    private static String detectScoreboardRealmLabel(){
        try{
            Map<String,Object> sb=scoreboard();
            if(sb==null||sb.isEmpty())return "";
            Object linesObj=sb.get("lines");
            if(!(linesObj instanceof List))return "";
            List<?> lines=(List<?>)linesObj;
            List<String> rawLines=new ArrayList<String>(lines.size());
            for(int i=0;i<lines.size();i++){
                Object entry=lines.get(i);
                String raw=null;
                if(entry instanceof Map){
                    Object t=((Map<?,?>)entry).get("text");
                    if(t!=null)raw=t.toString();
                }else if(entry instanceof String){
                    raw=(String)entry;
                }
                if(raw!=null&&!raw.isEmpty())rawLines.add(raw);
            }
            return dev.nightclient.renderer.map.WorldIdentityEngine.extractRealmLabel(rawLines);
        }catch(Throwable ignored){
            return "";
        }
    }
    static long biomeZoomSeedForMap(Minecraft mc){return currentBiomeZoomSeed(mc);}
    static String spawnKeyForMap(Minecraft mc){return lockedSpawnKey(mc);}
    public static String currentWorldId(){
        ClientRuntime rt=ClientRuntime.get();
        if(rt!=null&&rt.mapCache()!=null&&rt.mapCache().identity().isActive()){
            String wid=rt.mapCache().identity().worldId();
            if(wid!=null&&!wid.isEmpty())return wid;
        }
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null)return "";
        net.minecraft.client.server.IntegratedServer sp=mc.getSingleplayerServer();
        if(sp!=null){
            String folder="";
            try{
                java.nio.file.Path root=sp.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
                if(root!=null){
                    java.nio.file.Path norm=root.normalize();
                    if(norm.getFileName()!=null)folder=norm.getFileName().toString();
                }
            }catch(Throwable ignored){}
            if(folder.isEmpty()){
                try{folder=sp.getWorldData().getLevelName();}catch(Throwable ignored){}
            }
            String slug=sanitizeWorldSlug(folder);
            return slug.isEmpty()?"sp:default":("sp:"+slug);
        }
        net.minecraft.client.multiplayer.ServerData srv=mc.getCurrentServer();
        String host=srv==null?"":normalizeServerHost(srv.ip);
        if(host.isEmpty())host="server";
        long seed=currentBiomeZoomSeed(mc);
        if(seed!=0L)return "mp:"+host+"/s:"+Long.toHexString(seed);
        String spawn=lockedSpawnKey(mc);
        if(!spawn.isEmpty())return "mp:"+host+"/p:"+spawn;
        return "mp:"+host;
    }
    public static String currentWorldLabel(){
        ClientRuntime rt=ClientRuntime.get();
        if(rt!=null&&rt.mapCache()!=null&&rt.mapCache().identity().isActive()){
            String lbl=rt.mapCache().identity().worldLabel();
            if(lbl!=null&&!lbl.isEmpty())return lbl;
        }
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null)return "";
        net.minecraft.client.server.IntegratedServer sp=mc.getSingleplayerServer();
        if(sp!=null){
            try{
                String name=sp.getWorldData().getLevelName();
                if(name!=null&&!name.trim().isEmpty())return name.trim();
            }catch(Throwable ignored){}
            return dev.nightclient.i18n.I18n.text(ClientRuntime.language(),"world.singleplayer");
        }
        net.minecraft.client.multiplayer.ServerData srv=mc.getCurrentServer();
        String host=srv==null?"":normalizeServerHost(srv.ip);
        if(host.isEmpty())host=dev.nightclient.i18n.I18n.text(ClientRuntime.language(),"world.server");
        String realm=detectScoreboardRealmLabel();
        if(!realm.isEmpty())return host+" · "+realm;
        long seed=currentBiomeZoomSeed(mc);
        if(seed!=0L){
            String hex=Long.toHexString(seed);
            if(hex.length()>6)hex=hex.substring(0,6);
            return host+" · #"+hex;
        }
        return host;
    }
    public static boolean markHere(){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("waypoints")||mc.player==null||mc.level==null||runtime==null)return false;
        double x=mc.player.getX(),y=mc.player.getY(),z=mc.player.getZ();
        if(@@SCREEN@@==null&&mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult){
            net.minecraft.world.phys.BlockHitResult bhr=(net.minecraft.world.phys.BlockHitResult)mc.hitResult;
            if(bhr.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK){
                net.minecraft.core.BlockPos pos=bhr.getBlockPos();
                x=pos.getX()+0.5;y=pos.getY()+1.0;z=pos.getZ()+0.5;
            }
        }
        runtime.settings().waypoints.enabled=true;
        dev.nightclient.config.Waypoint added=runtime.settings().waypoints.add("",x,y,z,@@DIMENSION@@,currentWorldId(),currentWorldLabel());
        if(added!=null){runtime.changed();return true;}
        return false;
    }
    private static String itemMetadata(ItemStack stack){
        if(stack==null||stack.isEmpty())return "";
        StringBuilder metadata=new StringBuilder();
        try{Object tag=@@EXTRACT_STACK_TAG@@;if(tag!=null)metadata.append(tag); }catch(Throwable ignored){}
        try{@@ITEM_COMPONENTS_APPEND@@}catch(Throwable ignored){}
        return metadata.toString().toLowerCase(Locale.ROOT);
    }
    private static boolean hasMarker(String metadata,String key,String value){
        if(metadata==null||metadata.isEmpty())return false;
        String normalized=metadata.toLowerCase(Locale.ROOT).replace("\"", "").replace("'", "").replace(" ", "");
        String marker=value.toLowerCase(Locale.ROOT);
        return normalized.contains(key.toLowerCase(Locale.ROOT)+":{name:"+marker+"}")
            ||normalized.contains(key.toLowerCase(Locale.ROOT)+":{type:"+marker+"}")
            ||normalized.contains(key.toLowerCase(Locale.ROOT)+"={name:"+marker+"}")
            ||normalized.contains(key.toLowerCase(Locale.ROOT)+"={type:"+marker+"}");
    }
    private static String stripMcColors(String text){
        return dev.nightclient.api.FormattedText.stripFormattingAndAmpersand(text).trim();
    }
    private static String itemStackIconId(ItemStack stack){
        if(stack==null||stack.isEmpty())return "";
        String id=itemId(stack);
        if("minecraft:potion".equals(id)||"minecraft:splash_potion".equals(id)||"minecraft:lingering_potion".equals(id)){
            try{
                int rgb=@@EXTRACT_POTION_COLOR@@;
                if(rgb!=0&&rgb!=-1)return id+"#color:"+(rgb&0xFFFFFF);
            }catch(Throwable ignored){}
        }
        return id;
    }
    public static int ping(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.getConnection()==null)return 0;
        net.minecraft.client.multiplayer.PlayerInfo info=mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info!=null?Math.max(0,info.getLatency()):0;
    }
    public static int fps(){
        @@FPS_CODE@@
    }
    public static Map<String,Object> networkInfo(){
        Minecraft mc=Minecraft.getInstance();Map<String,Object> map=new LinkedHashMap<String,Object>();
        boolean worldActive=mc.player!=null&&mc.level!=null,connected=worldActive&&mc.getConnection()!=null;
        net.minecraft.client.multiplayer.PlayerInfo info=connected?mc.getConnection().getPlayerInfo(mc.player.getUUID()):null;
        boolean local=worldActive&&mc.getCurrentServer()==null;
        map.put("connected",connected);map.put("available",local||info!=null);
        map.put("ping",info==null?(local?0:-1):Math.max(0,info.getLatency()));
        map.put("serverAddress",worldActive?(mc.getCurrentServer()==null?dev.nightclient.i18n.I18n.text(ClientRuntime.language(),"world.singleplayer"):mc.getCurrentServer().ip):"");
        return map;
    }
    public static Map<String,Object> keystrokes(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.options==null)return Collections.emptyMap();
        Map<String,Object> map=new LinkedHashMap<String,Object>();
        map.put("w",mc.options.keyUp.isDown());
        map.put("a",mc.options.keyLeft.isDown());
        map.put("s",mc.options.keyDown.isDown());
        map.put("d",mc.options.keyRight.isDown());
        map.put("space",mc.options.keyJump.isDown());
        map.put("lmb",mc.options.keyAttack.isDown());
        map.put("rmb",mc.options.keyUse.isDown());
        map.put("cps_lmb",lmbClicks.size());
        map.put("cps_rmb",rmbClicks.size());
        return map;
    }
    public static Map<String,Object> coordinates(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null)return Collections.emptyMap();
        Map<String,Object> map=new LinkedHashMap<String,Object>();
        map.put("x",String.format(Locale.ROOT,"%.1f",mc.player.getX()));
        map.put("y",String.format(Locale.ROOT,"%.1f",mc.player.getY()));
        map.put("z",String.format(Locale.ROOT,"%.1f",mc.player.getZ()));
        map.put("dimension",currentDimension());
        map.put("facing",mc.player.getDirection()!=null?mc.player.getDirection().getName():"");
        map.put("speed",String.format(Locale.ROOT,"%.2f",playerSpeedBps));
        return map;
    }
    public static Map<String,Object> scoreboard(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null)return Collections.emptyMap();
        Scoreboard scoreboard=mc.level.getScoreboard();
        if(scoreboard==null)return Collections.emptyMap();
        @@SCOREBOARD_CODE@@
    }
    private static String formattedText(net.minecraft.network.chat.Component component){
        if(component==null)return "";final StringBuilder text=new StringBuilder();
        final boolean[] prevStyled={false};
        component.visit((style,value)->{
            if(value.isEmpty())return java.util.Optional.empty();
            net.minecraft.network.chat.TextColor color=style.getColor();
            boolean hasStyle=color!=null||style.isBold()||style.isItalic()||style.isUnderlined()||style.isStrikethrough()||style.isObfuscated();
            if(hasStyle||prevStyled[0])text.append('\u00a7').append('r');
            if(color!=null){String hex=String.format(Locale.ROOT,"%06x",color.getValue()&0xffffff);text.append('\u00a7').append('x');for(int i=0;i<hex.length();i++)text.append('\u00a7').append(hex.charAt(i));}
            if(style.isObfuscated())text.append('\u00a7').append('k');
            if(style.isBold())text.append('\u00a7').append('l');
            if(style.isStrikethrough())text.append('\u00a7').append('m');
            if(style.isUnderlined())text.append('\u00a7').append('n');
            if(style.isItalic())text.append('\u00a7').append('o');
            text.append(value);
            prevStyled[0]=hasStyle;
            return java.util.Optional.empty();
        },net.minecraft.network.chat.Style.EMPTY);
        return text.toString();
    }
    public static int mainHandCount(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null)return 1;
        ItemStack stack=mc.player.getMainHandItem();
        return stack.isEmpty()?1:stack.getCount();
    }
    private static boolean isRealPlayer(Minecraft mc,Player other){
        if(mc==null||other==null||other==mc.player||!other.isAlive()||other.isSpectator())return false;
        if(mc.getConnection()!=null){
            return mc.getConnection().getPlayerInfo(other.getUUID())!=null;
        }
        return true;
    }
    private static int localPingMs(Minecraft mc){
        if(mc==null||mc.player==null||mc.getConnection()==null)return 0;
        net.minecraft.client.multiplayer.PlayerInfo info=mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info!=null?Math.max(0,info.getLatency()):0;
    }
    private static boolean isRangedThreatItem(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;
        net.minecraft.world.item.Item item=stack.getItem();
        return item instanceof net.minecraft.world.item.ProjectileWeaponItem
            || item instanceof net.minecraft.world.item.TridentItem
            || item instanceof net.minecraft.world.item.EnderpearlItem
            || item instanceof net.minecraft.world.item.SnowballItem
            || item instanceof net.minecraft.world.item.EggItem;
    }
    private static boolean isNonPvpDamageType(String msgId){
        if(msgId==null||msgId.isEmpty())return false;
        switch(msgId){
            case "fall":
            case "inFire":
            case "onFire":
            case "lava":
            case "hotFloor":
            case "inWall":
            case "cramming":
            case "drown":
            case "starve":
            case "cactus":
            case "sweetBerryBush":
            case "freeze":
            case "stalagmite":
            case "fallingBlock":
            case "anvil":
            case "fallingStalactite":
            case "flyIntoWall":
            case "outOfWorld":
            case "dryout":
            case "outsideBorder":
            case "mob":
            case "sting":
            case "wither":
            case "sonic_boom":
            case "warden":
                return true;
            default:
                return false;
        }
    }
    public static CombatTagDetector.CombatStatus combatStatus(){
        Minecraft mc=Minecraft.getInstance();
        long now=System.nanoTime();
        float blockedAgo=lastLeaveBlockedNanos==0L?Float.POSITIVE_INFINITY:(float)((now-lastLeaveBlockedNanos)*1e-9);
        if(mc==null||mc.player==null||mc.level==null||mc.getSingleplayerServer()!=null||!mc.player.isAlive()||mc.player.getHealth()<=0f){
            return new CombatTagDetector.CombatStatus(false,-1,blockedAgo,lastLeaveBlockedReason);
        }
        ClientRuntime runtime=ClientRuntime.get();
        Settings.SafeCtLeave ctCfg=runtime!=null?runtime.settings().safeCtLeave:null;
        if(ctCfg==null||!ctCfg.isExtended()){
            CombatTagDetector.CombatMatch liveBossBar=liveCombatBossBar(mc);
            return new CombatTagDetector.CombatStatus(liveBossBar.active,liveBossBar.remainingSeconds,blockedAgo,lastLeaveBlockedReason);
        }
        syncCombatBossBar(mc,now);
        CombatTagDetector.CombatMatch packetCombat=combatTagTracker.status(now);
        int bestRemaining=packetCombat.remainingSeconds;
        boolean active=packetCombat.active;
        if(!active){
            try{
                Map<String,Object> sb=scoreboard();
                Object linesObj=sb!=null?sb.get("lines"):null;
                if(linesObj instanceof List){
                    for(Object entry:(List<?>)linesObj){
                        String line=entry instanceof Map?String.valueOf(((Map<?,?>)entry).get("text")):String.valueOf(entry);
                        CombatTagDetector.CombatMatch m=CombatTagDetector.parseScoreboardCombatText(line);
                        if(m.active){
                            active=true;
                            if(m.remainingSeconds>0&&(bestRemaining<0||m.remainingSeconds>bestRemaining))bestRemaining=m.remainingSeconds;
                        }
                    }
                }
            }catch(Throwable ignored){}
        }
        if(!active&&ctCfg.detectPvpHits&&lastPvpHitNanos!=0L){
            double elapsed=(now-lastPvpHitNanos)*1e-9;
            int limit=ctCfg.fallbackSeconds;
            if(elapsed>=0&&elapsed<limit){
                active=true;
                bestRemaining=Math.max(1,(int)Math.ceil(limit-elapsed));
            }
        }
        return new CombatTagDetector.CombatStatus(active,bestRemaining,blockedAgo,lastLeaveBlockedReason);
    }
    private static void clearCombatState(){
        combatTagTracker.clear();
        cancelPendingSafeLeave();
        lastPvpHitNanos=0L;
        lastOutgoingPlayerAttackNanos=0L;
        lastOutgoingAttackedPlayerId=Integer.MIN_VALUE;
        lastUnattributedHurtNanos=0L;
        lastNettyDamageNanos=0L;
        lastConfirmedNonPvpDamageNanos=0L;
    }
    private static Map<UUID,net.minecraft.client.gui.components.LerpingBossEvent> combatBossBars(Minecraft mc){
        if(mc.gui==null)return Collections.emptyMap();
        Object bossOverlay=@@BOSS_OVERLAY@@;
        if(!(bossOverlay instanceof dev.nightclient.platform.mixin.BossHealthOverlayAccessor))return Collections.emptyMap();
        return ((dev.nightclient.platform.mixin.BossHealthOverlayAccessor)bossOverlay).nightclient$events();
    }
    private static CombatTagDetector.CombatMatch liveCombatBossBar(Minecraft mc){
        CombatTagDetector.CombatMatch first=CombatTagDetector.CombatMatch.NONE;
        for(net.minecraft.client.gui.components.LerpingBossEvent bar:combatBossBars(mc).values()){
            CombatTagDetector.CombatMatch match=CombatTagDetector.parseLiveBossBar(bar.getName().getString());
            if(match==CombatTagDetector.DUEL_BOSS_BAR)return match;
            if(!first.active&&match.active)first=match;
        }
        return first;
    }
    private static void syncCombatBossBar(Minecraft mc,long now){
        Map<UUID,net.minecraft.client.gui.components.LerpingBossEvent> map=combatBossBars(mc);
        UUID bestId=null;
        CombatTagDetector.CombatMatch best=CombatTagDetector.CombatMatch.NONE;
        for(Map.Entry<UUID,net.minecraft.client.gui.components.LerpingBossEvent> entry:map.entrySet()){
            net.minecraft.client.gui.components.LerpingBossEvent bossEvent=entry.getValue();
            if(bossEvent==null||bossEvent.getName()==null)continue;
            CombatTagDetector.CombatMatch match=CombatTagDetector.parseBossBarText(bossEvent.getName().getString());
            if(match.active&&(bestId==null||match.remainingSeconds>best.remainingSeconds)){
                bestId=entry.getKey();
                best=match;
            }
        }
        combatTagTracker.observeBossBar(bestId,best,now);
    }
    private static boolean hasNearbyLeaveThreat(Minecraft mc,Settings.SafeCtLeave cfg){
        if(mc==null||mc.player==null||mc.level==null||cfg==null)return false;
        long now=System.nanoTime();
        if(lastOutgoingPlayerAttackNanos!=0L&&(now-lastOutgoingPlayerAttackNanos)<650_000_000L)return true;
        long recentHurt=Math.max(lastUnattributedHurtNanos,lastNettyDamageNanos);
        if(recentHurt>lastConfirmedNonPvpDamageNanos&&(now-recentHurt)<450_000_000L)return true;
        double r=Math.max(3.0,cfg.dangerRadius);
        double rSq=r*r;
        Vec3 myEyes=mc.player.getEyePosition(1.0f);
        for(Player other:mc.level.players()){
            if(!isRealPlayer(mc,other))continue;
            double dSq=distanceSquared(other,mc.player);
            boolean melee=dSq<=rSq&&(@@OTHER_SWINGING@@);
            boolean ranged=dSq<=256.0&&other.isUsingItem()&&isRangedThreatItem(other.getUseItem());
            if((melee||ranged)&&other.getViewVector(1.0f).dot(myEyes.subtract(other.getEyePosition(1.0f)).normalize())>=0.55
                &&hasPlayerLineOfSight(mc,myEyes,other,other.position()))return true;
        }
        Vec3 myCenter=mc.player.position().add(0,mc.player.getBbHeight()*0.5,0);
        for(Entity e:mc.level.entitiesForRendering()){
            if(e==null||!e.isAlive())continue;
            if(e instanceof net.minecraft.world.entity.projectile.Projectile){
                net.minecraft.world.entity.projectile.Projectile proj=(net.minecraft.world.entity.projectile.Projectile)e;
                if(distanceSquared(e,mc.player)>256.0||!(proj.getOwner() instanceof Player)
                    ||!isRealPlayer(mc,(Player)proj.getOwner()))continue;
                Vec3 velocity=e.getDeltaMovement();
                double speedSquared=velocity.lengthSqr();
                if(speedSquared<=0.0025)continue;
                Vec3 toPlayer=myCenter.subtract(e.position());
                double ticksToPlayer=velocity.dot(toPlayer)/speedSquared;
                if(ticksToPlayer>0&&ticksToPlayer<=8&&toPlayer.subtract(velocity.scale(ticksToPlayer)).lengthSqr()<=2.25)return true;
            }else if(e instanceof net.minecraft.world.entity.item.PrimedTnt&&distanceSquared(e,mc.player)<=56.25){
                net.minecraft.world.entity.item.PrimedTnt tnt=(net.minecraft.world.entity.item.PrimedTnt)e;
                if(@@TNT_FUSE_GET@@<=30){
                    Entity owner=tnt.getOwner();
                    if(owner==null||(owner instanceof Player&&isRealPlayer(mc,(Player)owner)))return true;
                }
            }
        }
        return false;
    }
    private static PendingLeaveGuard.Snapshot captureLeaveSnapshot(Minecraft mc,Settings.SafeCtLeave cfg,boolean combatActive){
        float hp=mc!=null&&mc.player!=null?mc.player.getHealth()+mc.player.getAbsorptionAmount():0f;
        int hurt=mc!=null&&mc.player!=null?mc.player.hurtTime:0;
        boolean screenOk=pendingDisconnectScreen==null||@@SCREEN@@==pendingDisconnectScreen;
        return new PendingLeaveGuard.Snapshot(
            combatActive,hp,hurt,lastPvpHitNanos,lastUnattributedHurtNanos,combatTagTracker.lastSignalNanos(),
            lastNettyDamageNanos,lastConfirmedNonPvpDamageNanos,screenOk,isShiftBypassHeld(cfg));
    }
    private static void pollPendingSafeLeave(Minecraft mc,ClientRuntime runtime){
        if(!pendingLeaveGuard.isActive())return;
        if(mc==null||mc.player==null||mc.level==null||mc.level!=world||mc.player!=player
            ||!mc.player.isAlive()||mc.player.getHealth()<=0f){
            cancelPendingSafeLeave();
            return;
        }
        Settings.SafeCtLeave cfg=runtime!=null?runtime.settings().safeCtLeave:null;
        if(cfg==null||!cfg.enabled||!cfg.isExtended()||!cfg.dangerGuard||FeaturePolicy.isBlocked("safeCtLeave")
            ||("disconnect".equals(pendingLeaveGuard.kind())&&!cfg.blockDisconnect)
            ||("window".equals(pendingLeaveGuard.kind())&&!cfg.blockWindowClose)
            ||("command".equals(pendingLeaveGuard.kind())&&!cfg.blockCommands)){
            cancelPendingSafeLeave();
            return;
        }
        CombatTagDetector.CombatStatus st=combatStatus();
        PendingLeaveGuard.Outcome outcome=pendingLeaveGuard.poll(System.nanoTime(),captureLeaveSnapshot(mc,cfg,st.active));
        if(outcome!=PendingLeaveGuard.Outcome.WAITING)pendingDisconnectScreen=null;
        if(outcome==PendingLeaveGuard.Outcome.ABORTED_HIT||outcome==PendingLeaveGuard.Outcome.ABORTED_CT){
            notifyCtBlocked(outcome==PendingLeaveGuard.Outcome.ABORTED_HIT?"hit":"ct",st.remainingSeconds);
        }else if(outcome==PendingLeaveGuard.Outcome.EXECUTE){
            Runnable replay=pendingLeaveGuard.takeReplay();
            if(replay!=null){
                replayingPendingLeave=true;
                try{replay.run();}finally{replayingPendingLeave=false;}
            }
        }
    }
    private static void cancelPendingSafeLeave(){
        pendingLeaveGuard.clear();
        pendingDisconnectScreen=null;
    }
    public static void onHurtAnimationPacket(int entityId){
        long now=System.nanoTime();
        if(entityId!=localPlayerEntityId)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null)return;
        if(!mc.isSameThread()){
            if((now-lastConfirmedNonPvpDamageNanos)>200_000_000L){
                lastNettyDamageNanos=now;
            }
            return;
        }
        if(mc.player==null||mc.level==null)return;
        if((now-lastConfirmedNonPvpDamageNanos)<250_000_000L)return;
        lastUnattributedHurtNanos=now;
        if(pendingLeaveGuard.isActive()){
            pollPendingSafeLeave(mc,ClientRuntime.get());
        }
    }
    public static void onDamageEventPacket(net.minecraft.network.protocol.game.ClientboundDamageEventPacket packet){
        if(packet==null)return;
        long now=System.nanoTime();
        int entityId=packet.entityId();
        int causeId=packet.sourceCauseId();
        if(entityId==lastOutgoingAttackedPlayerId&&lastOutgoingAttackedPlayerId!=Integer.MIN_VALUE
            &&(now-lastOutgoingPlayerAttackNanos)<650_000_000L
            &&localPlayerEntityId!=Integer.MIN_VALUE&&causeId==localPlayerEntityId){
            lastPvpHitNanos=now;
            return;
        }
        if(entityId!=localPlayerEntityId)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null)return;
        if(!mc.isSameThread()){
            if(causeId==localPlayerEntityId){
                lastConfirmedNonPvpDamageNanos=now;
            }else{
                lastNettyDamageNanos=now;
            }
            return;
        }
        if(mc.player==null||mc.level==null)return;
        net.minecraft.world.damagesource.DamageSource src=null;
        try{src=packet.getSource(mc.level);}catch(Throwable ignored){}
        Entity cause=src!=null?src.getEntity():null;
        Entity direct=src!=null?src.getDirectEntity():null;
        if(cause==null&&direct instanceof net.minecraft.world.entity.projectile.Projectile){
            cause=((net.minecraft.world.entity.projectile.Projectile)direct).getOwner();
        }
        if((cause instanceof Player&&cause!=mc.player&&isRealPlayer(mc,(Player)cause))
            ||(direct instanceof Player&&direct!=mc.player&&isRealPlayer(mc,(Player)direct))){
            lastPvpHitNanos=now;
            if(pendingLeaveGuard.isActive())pollPendingSafeLeave(mc,ClientRuntime.get());
            return;
        }
        if(cause==mc.player||cause!=null){
            lastConfirmedNonPvpDamageNanos=now;
            return;
        }
        if(direct!=null
            &&!(direct instanceof Player)
            &&!(direct instanceof net.minecraft.world.entity.projectile.Projectile)
            &&!(direct instanceof net.minecraft.world.entity.item.PrimedTnt)
            &&!(direct instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal)){
            lastConfirmedNonPvpDamageNanos=now;
            return;
        }
        String msgId=src!=null?src.getMsgId():"";
        if(isNonPvpDamageType(msgId)){
            lastConfirmedNonPvpDamageNanos=now;
            return;
        }
        lastUnattributedHurtNanos=now;
        if(pendingLeaveGuard.isActive()){
            pollPendingSafeLeave(mc,ClientRuntime.get());
        }
    }
    public static void onActionBarPacket(String text){
        if(text==null||text.isEmpty())return;
        onPacketCombatText(text);
        ClientRuntime rt=ClientRuntime.get();
        if(rt!=null&&rt.hwhelper()!=null){
            rt.hwhelper().explosiveThingCooldown().onServerCooldownMessage(text,System.currentTimeMillis());
        }
    }
    public static void onPacketCombatText(String text){
        observeCombatText(text,false);
    }
    public static void onChatCombatText(String text){
        observeCombatText(text,true);
    }
    private static void observeCombatText(String text,boolean chat){
        if(text==null||text.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||!mc.isSameThread())return;
        ClientRuntime runtime=ClientRuntime.get();
        Settings.SafeCtLeave cfg=runtime!=null?runtime.settings().safeCtLeave:null;
        if(cfg==null||!cfg.isExtended())return;
        long now=System.nanoTime();
        if(CombatTagDetector.isCombatEndText(text)){
            syncCombatBossBar(mc,now);
            combatTagTracker.endText();
            lastPvpHitNanos=0L;
            return;
        }
        CombatTagDetector.CombatMatch match=chat?CombatTagDetector.parseChatCombatText(text):CombatTagDetector.parseCombatText(text);
        if(!match.active)return;
        combatTagTracker.observeText(match,cfg.fallbackSeconds,now);
        if(pendingLeaveGuard.isActive())pollPendingSafeLeave(mc,runtime);
    }
    public static void onBossBarPacketUpdated(){
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||!mc.isSameThread())return;
        ClientRuntime runtime=ClientRuntime.get();
        Settings.SafeCtLeave cfg=runtime!=null?runtime.settings().safeCtLeave:null;
        if(cfg==null||!cfg.isExtended())return;
        if(pendingLeaveGuard.isActive()){
            pollPendingSafeLeave(mc,runtime);
        }else{
            syncCombatBossBar(mc,System.nanoTime());
        }
    }
    private static boolean isShiftBypassHeld(Settings.SafeCtLeave cfg){
        if(cfg==null||!cfg.isExtended()||!cfg.shiftBypass)return false;
        Minecraft mc=Minecraft.getInstance();
        return @@SHIFT_DOWN@@;
    }
    private static void notifyCtBlocked(String reason,int remainingSeconds){
        lastLeaveBlockedNanos=System.nanoTime();
        lastLeaveBlockedReason=reason==null?"":reason;
        long now=System.nanoTime();
        if(now-lastCtWarnChatNanos<1200000000L)return;
        lastCtWarnChatNanos=now;
        ClientRuntime runtime=ClientRuntime.get();
        String lang=runtime==null?ClientRuntime.language():dev.nightclient.i18n.I18n.language(runtime.settings().language);
        boolean bypass=runtime!=null&&runtime.settings().safeCtLeave!=null&&runtime.settings().safeCtLeave.shiftBypass;
        String timer=remainingSeconds>0?dev.nightclient.i18n.I18n.format(lang,"safeCtLeave.msg.timer",Collections.<String,Object>singletonMap("sec",Integer.valueOf(remainingSeconds))):"";
        String hint=bypass?dev.nightclient.i18n.I18n.text(lang,"safeCtLeave.msg.shift_hint"):"";
        Map<String,Object> args=new LinkedHashMap<String,Object>(4);
        args.put("timer",timer);
        args.put("hint",hint);
        String msg=dev.nightclient.i18n.I18n.format(lang,"hit".equals(reason)?"safeCtLeave.msg.hit_abort":"safeCtLeave.msg.blocked",args);
        sendChatMessage(msg);
    }
    public static boolean shouldBlockDisconnect(Runnable replayAction){
        Minecraft mc=Minecraft.getInstance();
        ClientRuntime runtime=ClientRuntime.get();
        Settings.SafeCtLeave cfg=safeCtSettings(mc,runtime);
        if(cfg==null||!cfg.blockDisconnect)return false;
        if(isShiftBypassHeld(cfg)){cancelPendingSafeLeave();return false;}
        CombatTagDetector.CombatStatus status=combatStatus();
        if(status.active){
            cancelPendingSafeLeave();
            if(!cfg.isExtended()||cfg.confirmDisconnect){
                confirmDisconnect(mc,runtime,status,replayAction);
            }else{
                notifyCtBlocked("disconnect",status.remainingSeconds);
            }
            return true;
        }
        if(!replayingPendingLeave&&cfg.isExtended()&&cfg.dangerGuard&&(pendingLeaveGuard.isActive()||hasNearbyLeaveThreat(mc,cfg))){
            if(!pendingLeaveGuard.isActive()){
                pendingDisconnectScreen=@@SCREEN@@;
                pendingLeaveGuard.begin("disconnect",replayAction,System.nanoTime(),localPingMs(mc),captureLeaveSnapshot(mc,cfg,false));
            }
            return true;
        }
        if(!replayingPendingLeave&&pendingLeaveGuard.isActive()&&(!cfg.isExtended()||!cfg.dangerGuard))cancelPendingSafeLeave();
        return false;
    }
    private static Settings.SafeCtLeave safeCtSettings(Minecraft mc,ClientRuntime runtime){
        if(runtime==null||mc==null||mc.player==null||mc.level==null||mc.getSingleplayerServer()!=null
            ||FeaturePolicy.isBlocked("safeCtLeave"))return null;
        Settings.SafeCtLeave cfg=runtime.settings().safeCtLeave;
        return cfg!=null&&cfg.enabled?cfg:null;
    }
    private static void confirmDisconnect(Minecraft mc,ClientRuntime runtime,CombatTagDetector.CombatStatus status,Runnable replayAction){
        final net.minecraft.client.gui.screens.Screen previousScreen=@@SCREEN@@;
        final Object previousPlayer=mc.player;
        final Object previousLevel=mc.level;
        final Object previousConnection=mc.getConnection();
        String lang=dev.nightclient.i18n.I18n.language(runtime.settings().language);
        String timer=ctTimer(lang,status.remainingSeconds);
        net.minecraft.network.chat.Component title=net.minecraft.network.chat.Component.nullToEmpty(dev.nightclient.i18n.I18n.text(lang,"safeCtLeave.confirm.title"));
        net.minecraft.network.chat.Component message=net.minecraft.network.chat.Component.nullToEmpty(dev.nightclient.i18n.I18n.format(lang,"safeCtLeave.confirm.message",Collections.<String,Object>singletonMap("timer",timer)));
        net.minecraft.network.chat.Component yes=net.minecraft.network.chat.Component.nullToEmpty(dev.nightclient.i18n.I18n.text(lang,"safeCtLeave.confirm.yes"));
        net.minecraft.network.chat.Component no=net.minecraft.network.chat.Component.nullToEmpty(dev.nightclient.i18n.I18n.text(lang,"safeCtLeave.confirm.no"));
        net.minecraft.client.gui.screens.Screen nextScreen=new net.minecraft.client.gui.screens.ConfirmScreen(confirmed->{
            if(mc.level==previousLevel&&mc.getConnection()==previousConnection){
                if(confirmed&&mc.player==previousPlayer)replayAction.run();
                else setMinecraftScreen(mc,previousScreen);
            }
        },title,message,yes,no);
        setMinecraftScreen(mc,nextScreen);
    }
    public static boolean shouldBlockWindowClose(){
        Minecraft mc=Minecraft.getInstance();
        Settings.SafeCtLeave cfg=safeCtSettings(mc,ClientRuntime.get());
        if(cfg==null||!cfg.isExtended()||!cfg.blockWindowClose)return false;
        if(isShiftBypassHeld(cfg)){cancelPendingSafeLeave();return false;}
        CombatTagDetector.CombatStatus status=combatStatus();
        if(status.active){
            cancelPendingSafeLeave();
            notifyCtBlocked("window",status.remainingSeconds);
            return true;
        }
        if(!replayingPendingLeave&&cfg.dangerGuard&&(pendingLeaveGuard.isActive()||hasNearbyLeaveThreat(mc,cfg))){
            if(!pendingLeaveGuard.isActive()){
                pendingLeaveGuard.begin("window",mc::stop,System.nanoTime(),localPingMs(mc),captureLeaveSnapshot(mc,cfg,false));
            }
            return true;
        }
        if(!replayingPendingLeave&&pendingLeaveGuard.isActive()&&!cfg.dangerGuard)cancelPendingSafeLeave();
        return false;
    }
    private static boolean shouldBlockCommand(String command,Runnable replayAction){
        if(command==null)return false;
        String input=command.trim();
        if(!input.startsWith("/")&&!input.startsWith("."))return false;
        Minecraft mc=Minecraft.getInstance();
        ClientRuntime runtime=ClientRuntime.get();
        Settings.SafeCtLeave cfg=safeCtSettings(mc,runtime);
        if(cfg==null||!cfg.blockCommands)return false;
        boolean extended=cfg.isExtended();
        boolean leaveCommand=extended?CombatTagDetector.isBlockedLeaveCommand(input)
            :CombatTagDetector.isBossBarLeaveCommand(input);
        if(!leaveCommand&&!(CombatTagDetector.isHolyWorldTransferCommand(input)&&isHolyWorldServer()))return false;
        if(isShiftBypassHeld(cfg)){cancelPendingSafeLeave();return false;}
        CombatTagDetector.CombatStatus status=combatStatus();
        if(status.active||cfg.blockCommandsOutsideCombat){
            cancelPendingSafeLeave();
            showBlockedLeaveCommand(runtime,input,status,extended);
            return true;
        }
        if(extended&&!replayingPendingLeave&&cfg.dangerGuard&&(pendingLeaveGuard.isActive()||hasNearbyLeaveThreat(mc,cfg))){
            if(!pendingLeaveGuard.isActive()){
                pendingLeaveGuard.begin("command",replayAction,System.nanoTime(),localPingMs(mc),captureLeaveSnapshot(mc,cfg,false));
            }
            return true;
        }
        if(!replayingPendingLeave&&pendingLeaveGuard.isActive()&&(!extended||!cfg.dangerGuard))cancelPendingSafeLeave();
        return false;
    }
    private static void showBlockedLeaveCommand(ClientRuntime runtime,String command,CombatTagDetector.CombatStatus status,boolean extended){
        long now=System.nanoTime();
        lastLeaveBlockedNanos=now;
        lastLeaveBlockedReason="command";
        Long previous=leaveCommandWarnings.get(command);
        if(previous!=null&&now-previous.longValue()<3_000_000_000L)return;
        leaveCommandWarnings.put(command,Long.valueOf(now));
        String lang=dev.nightclient.i18n.I18n.language(runtime.settings().language);
        String message=extended
            ?dev.nightclient.i18n.I18n.format(lang,"safeCtLeave.msg.pvp_command",Collections.<String,Object>singletonMap("timer",ctTimer(lang,status.remainingSeconds)))
            :dev.nightclient.i18n.I18n.format(lang,"safeCtLeave.msg.command_blocked",Collections.<String,Object>singletonMap("command",command));
        sendChatMessage(message);
    }
    private static String ctTimer(String lang,int seconds){
        return seconds>0?dev.nightclient.i18n.I18n.format(lang,"safeCtLeave.msg.timer",Collections.<String,Object>singletonMap("sec",Integer.valueOf(seconds))):"";
    }
    public static boolean isInCombat(){
        return combatStatus().active;
    }
    private static void setMinecraftScreen(Minecraft mc,net.minecraft.client.gui.screens.Screen nextScreen){
        if(mc==null)return;
        @@SET_SCREEN@@
    }
    private static void setActionbarMessage(Minecraft mc,String msg){
        if(mc==null||msg==null)return;
        @@SET_OVERLAY_MESSAGE@@
    }
    @@NBT_HELPERS@@
    private static net.minecraft.nbt.CompoundTag extractStackNbt(ItemStack stack){
        if(stack==null||stack.isEmpty())return null;
        try{
            Object tagObj=@@EXTRACT_STACK_TAG@@;
            if(tagObj instanceof net.minecraft.nbt.CompoundTag)return (net.minecraft.nbt.CompoundTag)tagObj;
        }catch(Throwable ignored){}
        return null;
    }
    private static net.minecraft.nbt.CompoundTag extractBukkitValues(ItemStack stack){
        return extractBukkitValues(extractStackNbt(stack));
    }
    private static CompoundTag extractBukkitValues(CompoundTag root){
        if(root==null)return null;
        if(root.contains("PublicBukkitValues"))return nbtCompound(root,"PublicBukkitValues");
        if(root.contains("publicBukkitValues"))return nbtCompound(root,"publicBukkitValues");
        return null;
    }
    private static String readBukkitKey(net.minecraft.nbt.CompoundTag pbv,String shortKey){
        if(pbv==null)return "";
        for(String k:nbtKeys(pbv)){
            if(k.equals(shortKey)||k.endsWith(":"+shortKey)){
                String val=nbtString(pbv,k);
                if(!val.isEmpty())return val;
            }
        }
        return "";
    }
    private static int readBukkitInt(net.minecraft.nbt.CompoundTag pbv,String shortKey){
        if(pbv==null)return 0;
        for(String k:nbtKeys(pbv)){
            if(k.equals(shortKey)||k.endsWith(":"+shortKey)){
                int v=nbtInt(pbv,k);
                if(v!=0)return v;
                String s=nbtString(pbv,k);
                if(!s.isEmpty()){try{return Integer.parseInt(s.trim());}catch(NumberFormatException ignored){}}
            }
        }
        return 0;
    }
    private static long readBukkitLong(net.minecraft.nbt.CompoundTag pbv,String shortKey){
        if(pbv==null)return 0L;
        for(String k:nbtKeys(pbv)){
            if(k.equals(shortKey)||k.endsWith(":"+shortKey)){
                long v=nbtLong(pbv,k);
                if(v!=0L)return v;
                int iv=nbtInt(pbv,k);
                if(iv!=0)return iv;
                String s=nbtString(pbv,k);
                if(!s.isEmpty()){try{return Long.parseLong(s.trim());}catch(NumberFormatException ignored){}}
            }
        }
        return 0L;
    }
    private static net.minecraft.nbt.CompoundTag extractGoldenSpawnerTag(ItemStack stack){
        net.minecraft.nbt.CompoundTag root=extractStackNbt(stack);
        if(root!=null&&hasBukkitKey(root,"gs_marker"))return root;
        net.minecraft.nbt.CompoundTag pbv=extractBukkitValues(stack);
        if(pbv!=null&&hasBukkitKey(pbv,"gs_marker"))return pbv;
        return null;
    }
    private static boolean hasBukkitKey(net.minecraft.nbt.CompoundTag pbv,String shortKey){
        if(pbv==null)return false;
        for(String k:nbtKeys(pbv)){
            if(k.equals(shortKey)||k.endsWith(":"+shortKey))return true;
        }
        return false;
    }
    public static void renderSlotHighlight(@@CONTEXT@@ graphics,Slot slot){
        if(graphics==null||slot==null||!slot.hasItem())return;
        ItemStack stack=slot.getItem();
        if(stack.getItem()!=net.minecraft.world.item.Items.SPAWNER)return;
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null)return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        boolean hwTooltipsActive=!FeaturePolicy.isBlocked("hwhelper")&&!FeaturePolicy.isBlocked("hwhelper.tooltips")&&hw!=null&&hw.enabled&&hw.tooltips!=null&&hw.tooltips.enabled;
        if(!hwTooltipsActive||!hw.tooltips.spawnerHighlight)return;
        net.minecraft.nbt.CompoundTag spTag=extractGoldenSpawnerTag(stack);
        if(spTag==null)return;
        String swordJson=readBukkitKey(spTag,"gs_sword_item");
        int color=TooltipsLogic.spawnerSlotHighlightColor(true,swordJson);
        if((color>>>24)!=0){
            @@SLOT_FILL_CALL@@
        }
    }
    public static boolean isTabAnimationEnabled(){
        ClientRuntime runtime=ClientRuntime.get();
        return !FeaturePolicy.isBlocked("tabAnimation")&&runtime!=null&&runtime.settings().tabAnimation!=null&&runtime.settings().tabAnimation.enabled;
    }
    public static boolean isTabAnimationActive(){
        return !FeaturePolicy.isBlocked("tabAnimation")&&tabAnimator.progress()>0.001f;
    }
    public static boolean renderAnimatedTabList(@@CONTEXT@@ graphics,net.minecraft.client.gui.components.PlayerTabOverlay tabList){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("tabAnimation")||runtime==null||runtime.settings().tabAnimation==null||!runtime.settings().tabAnimation.enabled||graphics==null||tabList==null){
            return false;
        }
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.level==null||mc.options==null)return false;
        Scoreboard sb=mc.level.getScoreboard();
        net.minecraft.world.scores.Objective obj=@@TAB_LIST_OBJECTIVE@@;
        boolean manyPlayers=mc.getConnection()!=null&&mc.getConnection().getListedOnlinePlayers().size()>1;
        boolean targetOpen=mc.options.keyPlayerList.isDown()&&(mc.getSingleplayerServer()==null||manyPlayers||obj!=null);
        dev.nightclient.runtime.TabAnimationLogic.Frame frame=tabAnimator.update(targetOpen,runtime.settings().tabAnimation,System.nanoTime());
        if(!frame.visible){
            tabList.setVisible(false);
            return true;
        }
        int screenW=mc.getWindow().getGuiScaledWidth();
        float cx=screenW*0.5f;
        tabList.setVisible(true);
        @@TAB_ANIM_PUSH_TRANSFORM@@
        try{
            @@TAB_ANIM_DRAW@@
        }finally{
            @@TAB_ANIM_POP_TRANSFORM@@
        }
        return true;
    }
    public static String openContainerTitle(){
        Minecraft mc=Minecraft.getInstance();
        return @@SCREEN@@ instanceof AbstractContainerScreen?@@SCREEN@@.getTitle().getString():null;
    }
    private static String readFirstBukkitValue(CompoundTag root,CompoundTag publicValues,String... keys){
        for(String key : keys){
            String value = nbtString(publicValues,key);
            if(value.isEmpty())value=nbtString(root,key);
            if(!value.isEmpty()) return value;
        }
        return "";
    }
    private static String extractJsonComponentText(String raw){
        if(raw==null||raw.isEmpty())return "";
        if(raw.charAt(0)!='{'&&raw.charAt(0)!='[')return raw;
        StringBuilder out=new StringBuilder();
        java.util.regex.Matcher m=JSON_TEXT_PATTERN.matcher(raw);
        while(m.find()){
            String piece=m.group(1).replace("\\\"","\"").replace("\\\\","\\");
            out.append(piece);
        }
        return out.length()>0?out.toString():raw;
    }
    private static String readLore(ItemStack stack){
        if(stack==null||stack.isEmpty())return "";
        try{
            @@READ_LORE_BODY@@
        }catch(Throwable ignored){}
        return "";
    }
    public static List<dev.nightclient.runtime.PlatformServices.ContainerSlot> containerSlots(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||!(@@SCREEN@@ instanceof AbstractContainerScreen))return Collections.emptyList();
        ContainerFeatureAccessor screen=(ContainerFeatureAccessor)(Object)@@SCREEN@@;
        Object playerInv = @@PLAYER_INVENTORY@@;
        List<dev.nightclient.runtime.PlatformServices.ContainerSlot> list=new ArrayList<dev.nightclient.runtime.PlatformServices.ContainerSlot>();
        List<Slot> slots = screen.nightclient$menu().slots;
        for(int i = 0; i < slots.size(); i++){
            Slot slot = slots.get(i);
            if(slot.container == playerInv) continue;
            ItemStack stack = slot.getItem();
            if(stack.isEmpty()) continue;
            String name = stack.getHoverName().getString();
            CompoundTag tag=extractStackNbt(stack);
            CompoundTag publicValues=extractBukkitValues(tag);
            String serverType=readFirstBukkitValue(tag,publicValues,"advancedserverselecter:server-type","advancedserverselector:server-type","server-type");
            String server=readFirstBukkitValue(tag,publicValues,"advancedserverselecter:server","advancedserverselector:server","server");
            String lore = readLore(stack);
            list.add(new dev.nightclient.runtime.PlatformServices.ContainerSlot(i, name, serverType, server, lore, itemId(stack)));
        }
        return list;
    }
    public static List<String> containerSlotNames(){
        Minecraft mc=Minecraft.getInstance();
        if(!(@@SCREEN@@ instanceof AbstractContainerScreen))return Collections.emptyList();
        ContainerFeatureAccessor screen=(ContainerFeatureAccessor)(Object)@@SCREEN@@;
        List<String> names=new ArrayList<String>();
        for(Slot slot:screen.nightclient$menu().slots){
            ItemStack stack=slot.getItem();
            names.add(stack.isEmpty()?"":stack.getHoverName().getString());
        }
        return names;
    }
    public static boolean clickContainerSlot(int slotIndex){
        Minecraft mc=Minecraft.getInstance();
        if(@@SCREEN@@ instanceof AbstractContainerScreen){
            ContainerFeatureAccessor screen=(ContainerFeatureAccessor)(Object)@@SCREEN@@;
            if(slotIndex>=0&&slotIndex<screen.nightclient$menu().slots.size()){
                Slot slot=screen.nightclient$menu().slots.get(slotIndex);
                screen.nightclient$quickMove(slot,slot.index,0,@@CLICK_TYPE@@.PICKUP);
                return true;
            }
        }
        return false;
    }
    public static boolean closeContainer(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||!(@@SCREEN@@ instanceof AbstractContainerScreen))return false;
        mc.player.closeContainer();
        return true;
    }
    public static boolean useSelectorItem(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||mc.gameMode==null)return false;
        if(@@SCREEN@@ instanceof AbstractContainerScreen)return false;
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        int match=-1;
        for(int i=0;i<9;i++){
            ItemStack s=inv.getItem(i);
            if(s.isEmpty())continue;
            String joined=(s.getHoverName().getString()+" "+readLore(s)+" "+itemId(s)).toLowerCase(Locale.ROOT);
            if(joined.contains("выбор режима")||joined.contains("выбрать режим")||joined.contains("server")||joined.contains("menu")||s.getItem()==net.minecraft.world.item.Items.COMPASS){
                match=i;
                if(joined.contains("выбор режима")||joined.contains("выбрать режим"))break;
            }
        }
        if(match<0)return false;
        @@SET_SELECTED_SLOT@@
        @@USE_MAIN_HAND_ITEM@@
        return true;
    }
    public static void sendChatMessage(String message){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player!=null&&message!=null){
            @@SEND_CLIENT_MESSAGE@@
        }
    }
    public static void sendCommandToServer(String command){
        if(command==null||command.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();
        try{
            @@SEND_COMMAND_TO_SERVER@@
        }catch(Throwable ignored){}
    }
    public static String lastChatMessage(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.gui==null)return "";
        Object chat=@@CHAT_COMPONENT@@;
        if(!(chat instanceof dev.nightclient.platform.mixin.ChatLinesAccessor))return "";
        List<?> list=((dev.nightclient.platform.mixin.ChatLinesAccessor)chat).nightclient$allMessages();
        if(list==null||list.isEmpty())return "";
        int limit=Math.min(list.size(),5);
        for(int i=0;i<limit;i++){
            String text=extractMessageText(list.get(i));
            if(text!=null&&!text.isEmpty())return text;
        }
        return "";
    }
    public static Object lastChatToken(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.gui==null)return null;
        Object chat=@@CHAT_COMPONENT@@;
        if(!(chat instanceof dev.nightclient.platform.mixin.ChatLinesAccessor))return null;
        List<?> list=((dev.nightclient.platform.mixin.ChatLinesAccessor)chat).nightclient$allMessages();
        return list!=null&&!list.isEmpty()?list.get(0):null;
    }
    public static boolean hasRecentChatMessage(String needle){
        if(needle==null||needle.isEmpty())return false;
        Minecraft mc=Minecraft.getInstance();
        if(mc.gui==null)return false;
        Object chat=@@CHAT_COMPONENT@@;
        if(!(chat instanceof dev.nightclient.platform.mixin.ChatLinesAccessor))return false;
        List<?> list=((dev.nightclient.platform.mixin.ChatLinesAccessor)chat).nightclient$allMessages();
        if(list==null||list.isEmpty())return false;
        String lowerNeedle=needle.toLowerCase(Locale.ROOT);
        int max=Math.min(list.size(),20);
        for(int i=0;i<max;i++){
            String text=extractMessageText(list.get(i));
            if(text!=null&&text.toLowerCase(Locale.ROOT).contains(lowerNeedle))return true;
        }
        return false;
    }
    public static Object currentWorldToken(){
        Minecraft mc=Minecraft.getInstance();
        return mc.level;
    }
    public static void formatTooltipLines(ItemStack stack,List<net.minecraft.network.chat.Component> lines){
        if(lines==null||lines.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||!mc.isSameThread())return;
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null)return;
        try{formatTooltipLinesMutable(mc,stack,lines,runtime);}catch(UnsupportedOperationException ignored){}
    }
    private static void applyHwTooltipPrices(List<net.minecraft.network.chat.Component> lines,int limit,ClientRuntime runtime,boolean inContainer,String screenTitle){
        if(!inContainer||FeaturePolicy.isBlocked("hwhelper.aucprice")||runtime.hwhelper()==null)return;
        if(screenTitle!=null&&(screenTitle.contains("Покупка")||screenTitle.contains("Биржа")))return;
        int n=Math.min(limit,lines.size());
        for(int i=0;i<n;i++){
            net.minecraft.network.chat.Component line=lines.get(i);
            if(line==null)continue;
            String raw=line.getString();
            String formatted=runtime.hwhelper().formatTooltipPrice(raw);
            if(formatted!=null&&!formatted.equals(raw)){
                lines.set(i,line.copy().append(net.minecraft.network.chat.Component.nullToEmpty(formatted.substring(raw.length()))));
            }
        }
    }
    private static void formatTooltipLinesMutable(Minecraft mc,ItemStack stack,List<net.minecraft.network.chat.Component> lines,ClientRuntime runtime){
        net.minecraft.client.gui.screens.Screen screen=mc.gui!=null?@@SCREEN@@:null;
        boolean inContainer=screen instanceof AbstractContainerScreen;
        net.minecraft.network.chat.Component titleComp=inContainer?((AbstractContainerScreen<?>)screen).getTitle():null;
        String screenTitle=titleComp!=null?titleComp.getString():null;
        Settings.Tooltips tt=runtime.settings().tooltips;
        Settings.HwHelper hwCfg=runtime.settings().hwhelper;
        Settings.HwTooltips hwTt=hwCfg==null?null:hwCfg.tooltips;
        boolean tooltipsEnabled=!FeaturePolicy.isBlocked("tooltips")&&tt!=null&&tt.enabled;
        boolean hwTooltipsActive=!FeaturePolicy.isBlocked("hwhelper")&&!FeaturePolicy.isBlocked("hwhelper.tooltips")&&hwCfg!=null&&hwCfg.enabled&&hwTt!=null&&hwTt.enabled;
        if((!tooltipsEnabled&&!hwTooltipsActive)||stack==null||stack.isEmpty()){
            applyHwTooltipPrices(lines,lines.size(),runtime,inContainer,screenTitle);
            return;
        }
        String lang=dev.nightclient.i18n.I18n.language(runtime.settings().language);
        String id=itemId(stack);
        if(hwTooltipsActive&&hwTt.knockbackHighlight&&TooltipsLogic.isSwordId(id)){
            String warnPrefix=dev.nightclient.i18n.I18n.text(lang,"tooltips.knockback.warn");
            for(int i=1;i<lines.size();i++){
                net.minecraft.network.chat.Component line=lines.get(i);
                if(line!=null&&TooltipsLogic.isKnockbackEnchantLine(line.getString())){
                    String clean=TooltipsLogic.stripColors(line.getString());
                    lines.set(i,net.minecraft.network.chat.Component.nullToEmpty(warnPrefix+"§c"+clean));
                }
            }
        }
        boolean isContainer=TooltipsLogic.isShulkerId(id)||TooltipsLogic.isBundleId(id);
        int shulkerTotalItems=0;
        boolean hasContainerItems=false;
        if(isContainer&&((tooltipsEnabled&&tt.shulkerPeek)||(hwTooltipsActive&&hwTt.auctionPrice))){
            List<ItemStack> contents=new ArrayList<ItemStack>();
            boolean[] isBundle=new boolean[1];
            float[] fullness=new float[1];
            if(extractContainerStacks(stack,contents,isBundle,fullness)){
                for(int ci=0;ci<contents.size();ci++){
                    ItemStack cs=contents.get(ci);
                    if(cs!=null&&!cs.isEmpty()){
                        hasContainerItems=true;
                        shulkerTotalItems+=cs.getCount();
                    }
                }
            }
        }
        if(tooltipsEnabled&&tt.shulkerPeek&&tt.hideVanillaList&&TooltipsLogic.isShulkerId(id)&&hasContainerItems&&isContainerPeekTriggered(mc,tt)){
            for(int i=lines.size()-1;i>=1;i--){
                net.minecraft.network.chat.Component c=lines.get(i);
                if(c!=null&&TooltipsLogic.isVanillaShulkerContentLine(c.getString())){
                    lines.remove(i);
                }
            }
        }
        List<String> rawLines=new ArrayList<String>(lines.size());
        boolean hasExchangeMarker=false;
        for(int i=0;i<lines.size();i++){
            net.minecraft.network.chat.Component c=lines.get(i);
            String s=c==null?"":c.getString();
            rawLines.add(s);
            if(!hasExchangeMarker&&s.toLowerCase(Locale.ROOT).contains("за 1 коин"))hasExchangeMarker=true;
        }
        int originalLineCount=lines.size();
        applyHwTooltipPrices(lines,originalLineCount,runtime,inContainer,screenTitle);
        if(hwTooltipsActive){
            String meta=itemMetadata(stack);
            TooltipsLogic.HwItemInfo info=TooltipsLogic.classifyItem(id,stack.getHoverName().getString(),rawLines,meta);
            if(info.category==TooltipsLogic.Category.RAID&&info.raidRadius>0.5f){
                String radLine=dev.nightclient.i18n.I18n.format(lang,"tooltips.line.raid_radius",Collections.<String,Object>singletonMap("radius",Integer.valueOf(Math.round(info.raidRadius))));
                lines.add(net.minecraft.network.chat.Component.nullToEmpty(radLine));
            }
            if(hwTt.auctionPrice&&inContainer){
                TooltipsLogic.AuctionPriceInfo priceInfo=TooltipsLogic.parseAuctionPrice(rawLines,stack.getCount(),shulkerTotalItems);
                if(priceInfo!=null){
                    String priceLine=TooltipsLogic.formatAuctionPriceLine(priceInfo,lang);
                    if(!priceLine.isEmpty())lines.add(net.minecraft.network.chat.Component.nullToEmpty(priceLine));
                }
            }
            if(hwTt.coinExchange&&inContainer&&runtime.hwhelper()!=null&&(hasExchangeMarker||(screenTitle!=null&&screenTitle.contains("Биржа")))){
                TooltipsLogic.ExchangeOrderInfo exInfo=TooltipsLogic.parseExchangeOrder(rawLines,runtime.hwhelper().rate());
                if(exInfo!=null){
                    if(exInfo.rateLineIndex>=0&&exInfo.rateLineIndex<lines.size()){
                        String suffix=TooltipsLogic.formatExchangeDiffSuffix(exInfo,lang);
                        if(!suffix.isEmpty()){
                            lines.set(exInfo.rateLineIndex,lines.get(exInfo.rateLineIndex).copy().append(net.minecraft.network.chat.Component.nullToEmpty(suffix)));
                        }
                    }
                    String payoutLine=TooltipsLogic.formatExchangePayoutLine(exInfo,lang);
                    if(!payoutLine.isEmpty())lines.add(net.minecraft.network.chat.Component.nullToEmpty(payoutLine));
                }
            }
            if(hwTt.goldenSpawners&&stack.getItem()==net.minecraft.world.item.Items.SPAWNER){
                net.minecraft.nbt.CompoundTag spTag=extractGoldenSpawnerTag(stack);
                if(spTag!=null){
                    String mobType=readBukkitKey(spTag,"gs_mob_type");
                    int killsTotal=(int)Math.min(Integer.MAX_VALUE,readBukkitLong(spTag,"gs_kills_total"));
                    int killsRem=(int)Math.min(Integer.MAX_VALUE,readBukkitLong(spTag,"gs_kills_remaining"));
                    int totalEggs=readBukkitInt(spTag,"gs_total_eggs");
                    String swordJson=readBukkitKey(spTag,"gs_sword_item");
                    TooltipsLogic.GoldenSpawnerInfo spInfo=TooltipsLogic.parseGoldenSpawner(mobType,killsTotal,killsRem,totalEggs,swordJson);
                    List<String> spLines=TooltipsLogic.formatGoldenSpawnerLines(spInfo,lang);
                    for(int si=0;si<spLines.size();si++)lines.add(net.minecraft.network.chat.Component.nullToEmpty(spLines.get(si)));
                }
            }
            if(hwTt.specialCompass&&stack.getItem()==net.minecraft.world.item.Items.COMPASS){
                net.minecraft.nbt.CompoundTag root=extractStackNbt(stack);
                net.minecraft.nbt.CompoundTag pbv=extractBukkitValues(stack);
                net.minecraft.nbt.CompoundTag radar=null;
                if(root!=null&&root.contains("region-radar"))radar=nbtCompound(root,"region-radar");
                else if(pbv!=null){
                    for(String k:nbtKeys(pbv)){
                        if(k.equals("region-radar")||k.endsWith(":region-radar")){radar=nbtCompound(pbv,k);break;}
                    }
                }
                if(radar!=null&&!radar.isEmpty()){
                    long delayMs=nbtLong(radar,"delay");
                    boolean hasTarget=radar.contains("target");
                    int tx=0,tz=0;Integer ty=null;
                    if(hasTarget){
                        net.minecraft.nbt.CompoundTag tgt=nbtCompound(radar,"target");
                        tx=nbtInt(tgt,"x");
                        tz=nbtInt(tgt,"z");
                        if(tgt.contains("y"))ty=Integer.valueOf(nbtInt(tgt,"y"));
                    }
                    List<String> compLines=TooltipsLogic.formatSpecialCompassLines(delayMs,hasTarget,tx,ty,tz,System.currentTimeMillis(),lang);
                    for(int ci=0;ci<compLines.size();ci++)lines.add(net.minecraft.network.chat.Component.nullToEmpty(compLines.get(ci)));
                }
            }
        }
        if(tooltipsEnabled&&tt.showDurability&&stack.isDamageableItem()&&stack.getMaxDamage()>0){
            boolean alreadyHasDur=false;
            for(int i=1;i<rawLines.size();i++){
                String lower=TooltipsLogic.stripColors(rawLines.get(i)).toLowerCase(Locale.ROOT);
                if(lower.startsWith("durability:")||lower.startsWith("прочность:")){alreadyHasDur=true;break;}
            }
            if(!alreadyHasDur){
                String durLine=TooltipsLogic.formatDurabilityLine(stack.getDamageValue(),stack.getMaxDamage(),lang);
                if(!durLine.isEmpty())lines.add(net.minecraft.network.chat.Component.nullToEmpty(durLine));
            }
        }
    }
    private static boolean isContainerPeekTriggered(Minecraft mc,Settings.Tooltips tt){
        if(tt==null||!tt.enabled||!tt.shulkerPeek)return false;
        if("shift".equals(tt.peekTrigger))return @@SHIFT_DOWN@@;
        return true;
    }
    public static void onContainerScreenInit(Object screenObj){
        if(screenObj==null||screenObj==lastCenteredContainerScreen)return;
        lastCenteredContainerScreen=screenObj;
        if(!(screenObj instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen||screenObj instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen))return;
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("tweaksy.cursorFix")||runtime==null||runtime.settings().tweaksy==null||!runtime.settings().tweaksy.enabled
            ||runtime.settings().tweaksy.cursorFix==null||!runtime.settings().tweaksy.cursorFix.enabled)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.getWindow()==null||mc.mouseHandler==null)return;
        double cx=mc.getWindow().getScreenWidth()/2.0;
        double cy=mc.getWindow().getScreenHeight()/2.0;
        try{
            if(mc.mouseHandler instanceof dev.nightclient.platform.mixin.MouseHandlerAccessor){
                ((dev.nightclient.platform.mixin.MouseHandlerAccessor)mc.mouseHandler).nightclient$setXpos(cx);
                ((dev.nightclient.platform.mixin.MouseHandlerAccessor)mc.mouseHandler).nightclient$setYpos(cy);
            }
            @@CURSOR_FIX_CENTER_CALL@@
        }catch(Throwable ignored){}
    }
    public static boolean beginContainerTooltip(@@CONTEXT@@ graphics,Object screenObj,int mouseX,int mouseY){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("tooltips")||runtime==null||runtime.settings().tooltips==null||!runtime.settings().tooltips.enabled){
            hoveredTooltipStack=ItemStack.EMPTY;hoveredHwInfo=TooltipsLogic.HwItemInfo.NONE;return false;
        }
        Minecraft mc=Minecraft.getInstance();
        boolean ctrlDown=@@CTRL_DOWN@@;
        if(ctrlDown&&!lockedPeekStack.isEmpty()&&lastLockedPeekBoundsValid
            &&mouseX>=lastLockedPeekBounds[0]&&mouseX<=lastLockedPeekBounds[0]+lastLockedPeekBounds[2]
            &&mouseY>=lastLockedPeekBounds[1]&&mouseY<=lastLockedPeekBounds[1]+lastLockedPeekBounds[3]){
            renderContainerPeekOverlay(graphics,screenObj,mouseX,mouseY);
            return true;
        }
        if(!(screenObj instanceof ContainerFeatureAccessor)){
            hoveredTooltipStack=ItemStack.EMPTY;hoveredHwInfo=TooltipsLogic.HwItemInfo.NONE;return false;
        }
        Slot slot=((ContainerFeatureAccessor)screenObj).nightclient$hoveredSlot();
        if(slot==null||!slot.hasItem()){
            hoveredTooltipStack=ItemStack.EMPTY;hoveredHwInfo=TooltipsLogic.HwItemInfo.NONE;return false;
        }
        ItemStack stack=slot.getItem();
        setHoveredTooltipContext(stack);
        return false;
    }
    private static void setHoveredTooltipContext(ItemStack stack){
        if(stack==null||stack.isEmpty()){
            hoveredTooltipStack=ItemStack.EMPTY;hoveredHwInfo=TooltipsLogic.HwItemInfo.NONE;hoveredTooltipNanos=0L;return;
        }
        hoveredTooltipStack=stack.copy();
        hoveredTooltipNanos=System.nanoTime();
        String id=itemId(stack);
        String loreStr=readLore(stack);
        List<String> loreLines=loreStr.isEmpty()?Collections.<String>emptyList():Arrays.asList(loreStr.split("\\n"));
        hoveredHwInfo=TooltipsLogic.classifyItem(id,stack.getHoverName().getString(),loreLines,itemMetadata(stack));
    }
    public static void recordTooltipRect(int x,int y,int w,int h){
        lastTooltipRectX=x;lastTooltipRectY=y;lastTooltipRectW=w;lastTooltipRectH=h;
        lastTooltipRectNanos=System.nanoTime();
    }
    public static boolean renderCustomTooltipBackdrop(@@CONTEXT@@ graphics,int x,int y,int w,int h){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("tooltips")||runtime==null||graphics==null)return false;
        Settings.Tooltips tt=runtime.settings().tooltips;
        if(tt==null||!tt.enabled||"vanilla".equals(tt.style))return false;
        Minecraft mc=Minecraft.getInstance();
        int screenW=mc.getWindow().getGuiScaledWidth();
        int screenH=mc.getWindow().getGuiScaledHeight();
        boolean hw="hw".equals(tt.style);
        String lang=runtime.settings().language;
        int accent=0;
        String badge="";
        Settings.HwHelper hwCfg=runtime.settings().hwhelper;
        boolean hwTtActive=!FeaturePolicy.isBlocked("hwhelper")&&!FeaturePolicy.isBlocked("hwhelper.tooltips")&&hwCfg!=null&&hwCfg.enabled&&hwCfg.tooltips!=null&&hwCfg.tooltips.enabled;
        boolean freshContainerHover=(@@SCREEN@@ instanceof AbstractContainerScreen)&&(System.nanoTime()-hoveredTooltipNanos)<120_000_000L;
        if(hw&&hwTtActive&&freshContainerHover&&hoveredHwInfo!=null&&hoveredHwInfo!=TooltipsLogic.HwItemInfo.NONE){
            if(hwCfg.tooltips.rarityBorder&&hoveredHwInfo.hasAccent())accent=hoveredHwInfo.accentColor;
            if(tt.showItemHeader)badge=hoveredHwInfo.badge(lang);
        }
        @@FLUSH_GUI@@
        NativeCanvas canvas=new NativeCanvas(graphics,screenW,screenH);
        try{runtime.renderTooltipBackdrop(canvas,x,y,w,h,accent,hw,badge);}
        finally{canvas.finish();}
        return true;
    }
    public static void renderContainerPeekOverlay(@@CONTEXT@@ graphics,Object screenObj,int mouseX,int mouseY){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("tooltips")||runtime==null||graphics==null)return;
        Settings.Tooltips tt=runtime.settings().tooltips;
        if(tt==null||!tt.enabled||!tt.shulkerPeek)return;
        Minecraft mc=Minecraft.getInstance();
        boolean ctrlDown=@@CTRL_DOWN@@;
        boolean altDown=@@ALT_DOWN@@;
        if(altDown&&!altTogglePrevDown){altFlippedPeekMode=!altFlippedPeekMode;}
        altTogglePrevDown=altDown;
        ItemStack target=ItemStack.EMPTY;
        boolean locked=false;
        float ax=mouseX+12f,ay=mouseY-12f,aw=120f,ah=36f;
        boolean recentRect=(System.nanoTime()-lastTooltipRectNanos)<60000000L&&lastTooltipRectW>0f;
        if(recentRect){ax=lastTooltipRectX;ay=lastTooltipRectY;aw=lastTooltipRectW;ah=lastTooltipRectH;}
        if(ctrlDown&&!lockedPeekStack.isEmpty()){
            target=lockedPeekStack;
            locked=true;
            ax=lockedAnchorX;ay=lockedAnchorY;aw=lockedAnchorW;ah=lockedAnchorH;
        }else{
            if(screenObj instanceof ContainerFeatureAccessor){
                Slot slot=((ContainerFeatureAccessor)screenObj).nightclient$hoveredSlot();
                if(slot!=null&&slot.hasItem())target=slot.getItem();
            }
            if(!target.isEmpty()&&ctrlDown&&isPeekableContainer(target)){
                lockedPeekStack=target.copy();
                lockedAnchorX=ax;lockedAnchorY=ay;lockedAnchorW=aw;lockedAnchorH=ah;
                locked=true;
            }else if(!ctrlDown){
                lockedPeekStack=ItemStack.EMPTY;
                lastLockedPeekBoundsValid=false;
            }
        }
        if(target.isEmpty()||!isPeekableContainer(target)){lastLockedPeekBoundsValid=false;return;}
        if(!locked&&!isContainerPeekTriggered(mc,tt)){lastLockedPeekBoundsValid=false;return;}
        List<ItemStack> rawStacks=new ArrayList<ItemStack>();
        boolean[] isBundle=new boolean[1];
        float[] fullness=new float[1];
        boolean extracted=extractContainerStacks(target,rawStacks,isBundle,fullness);
        String containerId=itemId(target);
        if(!extracted&&!TooltipsLogic.isShulkerId(containerId)&&!TooltipsLogic.isBundleId(containerId))return;
        boolean bundle=isBundle[0]||TooltipsLogic.isBundleId(containerId);
        int maxSlots=bundle?Math.max(1,rawStacks.size()):Math.max(27,rawStacks.size());
        if(!bundle&&maxSlots>27)maxSlots=27;
        Arrays.fill(tooltipItemCache,null);
        tooltipItemCache[50]=target.copy();
        List<TooltipsLogic.PeekEntry> rawEntries=new ArrayList<TooltipsLogic.PeekEntry>();
        int usedSlots=0;
        for(int i=0;i<rawStacks.size()&&i<48;i++){
            ItemStack s=rawStacks.get(i);
            if(s==null||s.isEmpty())continue;
            usedSlots++;
            tooltipItemCache[i]=s.copy();
            rawEntries.add(new TooltipsLogic.PeekEntry(i,300+i,itemId(s),s.getHoverName().getString(),s.getCount(),s.getDamageValue(),s.getMaxDamage(),s.isEnchanted()));
        }
        boolean defaultCompact="compact".equals(tt.peekMode);
        boolean compact=bundle|| (altFlippedPeekMode?!defaultCompact:defaultCompact);
        List<TooltipsLogic.PeekEntry> displayList=compact?TooltipsLogic.compactEntries(rawEntries):rawEntries;
        List<TooltipOverlayRenderer.SlotEntry> renderEntries=new ArrayList<TooltipOverlayRenderer.SlotEntry>(displayList.size());
        for(int i=0;i<displayList.size();i++){
            TooltipsLogic.PeekEntry e=displayList.get(i);
            InventorySlot invSlot=new InventorySlot(e.cacheSlot,e.itemId,e.displayName,e.count,e.damage,e.maxDamage,e.enchanted);
            renderEntries.add(new TooltipOverlayRenderer.SlotEntry(e.slotIndex,invSlot,TooltipsLogic.formatItemCount(e.count)));
        }
        int accent=0;
        if(tt.colorByShulker&&TooltipsLogic.isShulkerId(containerId)){
            accent=TooltipsLogic.shulkerDyeColor(containerId);
        }else if(bundle){
            accent=0xffd49a6a;
        }
        TooltipOverlayRenderer.ContainerPeek peek=new TooltipOverlayRenderer.ContainerPeek(
            TooltipsLogic.stripColors(target.getHoverName().getString()),containerId,350,accent,bundle,compact,locked,usedSlots,maxSlots,fullness[0],renderEntries);
        int screenW=mc.getWindow().getGuiScaledWidth();
        int screenH=mc.getWindow().getGuiScaledHeight();
        @@FLUSH_GUI@@
        int hoveredCacheSlot=-1;
        NativeCanvas canvas=new NativeCanvas(graphics,screenW,screenH);
        try{
            hoveredCacheSlot=runtime.renderContainerPeek(
                canvas,peek,ax,ay,aw,ah,screenW,screenH,mouseX,mouseY,lastLockedPeekBounds);
            lastLockedPeekBoundsValid=locked;
        }finally{canvas.finish();}
        if(locked&&hoveredCacheSlot>=300&&hoveredCacheSlot<348){
            ItemStack inner=tooltipItemCache[hoveredCacheSlot-300];
            if(inner!=null&&!inner.isEmpty()){
                setHoveredTooltipContext(inner);
                @@RENDER_STACK_TOOLTIP@@
            }
        }
    }
    private static boolean isPeekableContainer(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;
        String id=itemId(stack);
        if(TooltipsLogic.isShulkerId(id)||TooltipsLogic.isBundleId(id))return true;
        return id.endsWith("_chest")||id.equals("minecraft:chest")||id.equals("minecraft:barrel")||id.equals("minecraft:dispenser")||id.equals("minecraft:dropper")||id.equals("minecraft:hopper");
    }
    private static boolean extractContainerStacks(ItemStack stack,List<ItemStack> out,boolean[] isBundleOut,float[] fullnessOut){
        if(stack==null||stack.isEmpty())return false;
        try{
            @@EXTRACT_CONTAINER_ITEMS@@
        }catch(Throwable ignored){}
        return false;
    }
    private static void formatScreenTitle(Object screenObj,ClientRuntime runtime){
        if(!(screenObj instanceof net.minecraft.client.gui.screens.Screen))return;
        net.minecraft.client.gui.screens.Screen screen=(net.minecraft.client.gui.screens.Screen)screenObj;
        String titleStr=screen.getTitle().getString();
        if(titleStr!=null&&titleStr.contains("Аукцион")&&!titleStr.contains("1 |❘|")){
            String formatted=runtime.hwhelper().formatContainerTitle(titleStr);
            try{
                for(java.lang.reflect.Field f:net.minecraft.client.gui.screens.Screen.class.getDeclaredFields()){
                    if(net.minecraft.network.chat.Component.class.isAssignableFrom(f.getType())){
                        f.setAccessible(true);
                        Object val=f.get(screen);
                        if(val==screen.getTitle()){
                            f.set(screen,screen.getTitle().copy().append(net.minecraft.network.chat.Component.nullToEmpty(formatted.substring(titleStr.length()))));
                            break;
                        }
                    }
                }
            }catch(Throwable ignored){}
        }
    }
    public static boolean onBetterChatClear(boolean clearSentMsgHistory){
        ClientRuntime runtime=ClientRuntime.get();
        if(!FeaturePolicy.isBlocked("betterChat")&&runtime!=null&&runtime.settings().betterChat!=null&&runtime.settings().betterChat.enabled&&runtime.settings().betterChat.keepHistory&&clearSentMsgHistory){
            return true;
        }
        chatDedup.clear();
        chatSlideOffset=0f;chatBoxH=0f;chatBoxW=0f;chatBoxAlpha=0f;chatCardActive=false;chatLastOriginValid=false;
        return false;
    }
    public static int betterChatHistoryLimit(int original){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled)return original;
        return Math.max(original,runtime.settings().betterChat.historyLimit);
    }
    public static boolean betterChatHideSignatureBar(){
        ClientRuntime runtime=ClientRuntime.get();
        return !FeaturePolicy.isBlocked("betterChat")&&runtime!=null&&runtime.settings().betterChat!=null&&runtime.settings().betterChat.enabled&&runtime.settings().betterChat.hideSignatureBar;
    }
    private static float betterChatVanillaTextX(double vanillaScale){
        return @@BETTER_CHAT_VANILLA_TEXT_X@@;
    }
    private static void enableBetterChatGlScissor(Minecraft mc,int x1,int y1,int x2,int y2){
        chatPrevScissor=org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_SCISSOR_BOX,chatPrevScissorBox);
        double gs=mc.getWindow().getGuiScale();
        int fbH=mc.getWindow().getHeight();
        int sx=Math.max(0,(int)Math.floor(x1*gs));
        int sw=Math.max(0,(int)Math.ceil((x2-x1)*gs));
        int sh=Math.max(0,(int)Math.ceil((y2-y1)*gs));
        int sy=Math.max(0,fbH-(int)Math.ceil(y2*gs));
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        org.lwjgl.opengl.GL11.glScissor(sx,sy,sw,sh);
    }
    private static void disableBetterChatGlScissor(){
        org.lwjgl.opengl.GL11.glScissor(chatPrevScissorBox[0],chatPrevScissorBox[1],chatPrevScissorBox[2],chatPrevScissorBox[3]);
        if(chatPrevScissor)org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        else org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
    }
    private static int measureLineWidth(net.minecraft.client.gui.Font font,Object entry){
        if(font==null||entry==null)return 0;
        if(entry instanceof net.minecraft.util.FormattedCharSequence)return font.width((net.minecraft.util.FormattedCharSequence)entry);
        if(entry instanceof net.minecraft.network.chat.Component)return font.width((net.minecraft.network.chat.Component)entry);
        if(entry instanceof String)return font.width((String)entry);
        @@MEASURE_GUI_MESSAGE_WIDTH@@
        return font.width(extractMessageText(entry));
    }
    private static double[] unmapBetterChatPointer(Object chatObj,double mouseX,double mouseY){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled)return new double[]{mouseX,mouseY};
        Minecraft mc=Minecraft.getInstance();
        int screenW=mc.getWindow().getGuiScaledWidth();
        int screenH=mc.getWindow().getGuiScaledHeight();
        double vanillaScale=(chatObj instanceof dev.nightclient.platform.mixin.ChatLinesAccessor)
            ?((dev.nightclient.platform.mixin.ChatLinesAccessor)chatObj).nightclient$chatScale():1.0;
        float vanillaTextX=betterChatVanillaTextX(vanillaScale);
        float vanillaBottomY=screenH-40f;
        float ox,oy,hs;
        if(chatLastOriginValid&&chatTextOriginBottomY>0f){
            ox=chatTextOriginX;oy=chatTextOriginBottomY;hs=chatHudScale;
        }else{
            Settings.BetterChat cfg=runtime.settings().betterChat;
            float[] anchor=BetterChatLogic.computeHudAnchor(cfg.anchorX,cfg.anchorY,cfg.offsetX,cfg.offsetY,cfg.scale,screenW,screenH);
            boolean drawCard="rounded".equals(cfg.backgroundStyle)||"compact".equals(cfg.backgroundStyle);
            hs=anchor[2];
            ox=Math.max(2f,anchor[0])+(drawCard?6f*hs:0f);
            oy=Math.max(18f,Math.min(screenH-2f,anchor[1]))-(drawCard?4f*hs:0f);
        }
        return BetterChatLogic.screenToVanillaChat(mouseX,mouseY,ox,oy,hs,vanillaTextX,vanillaBottomY);
    }
    public static double betterChatUnmapMouseX(Object chatObj,double mouseX){
        return unmapBetterChatPointer(chatObj,mouseX,0.0)[0];
    }
    public static double betterChatUnmapMouseY(Object chatObj,double mouseY){
        return unmapBetterChatPointer(chatObj,0.0,mouseY)[1];
    }
    @@BETTER_CHAT_CLICK_MATRIX_METHOD@@
    public static boolean betterChatNeedsBackdrop(){
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled)return false;
        Settings.BetterChat cfg=runtime.settings().betterChat;
        return chatCardActive&&cfg.blur&&cfg.backgroundOpacity>0.02f&&("rounded".equals(cfg.backgroundStyle)||"compact".equals(cfg.backgroundStyle));
    }
    public static BetterChatLogic.ChatToastStatus chatToast(){
        if(chatToastNanos==0L||chatToastText.isEmpty())return null;
        float age=(float)((System.nanoTime()-chatToastNanos)*1e-9);
        if(age>=2.2f){chatToastText="";chatToastNanos=0L;return null;}
        return new BetterChatLogic.ChatToastStatus(chatToastText,age);
    }
    public static net.minecraft.network.chat.Component prepareBetterChatMessage(Object chatObj,net.minecraft.network.chat.Component message){
        if(message==null)return null;
        String rawPlain=message.getString();
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime!=null){
            String formatted=formattedText(message);
            runtime.onIncomingChatLine(rawPlain,formatted.isEmpty()?rawPlain:formatted);
            handleTreasureCompassChat(Minecraft.getInstance(),runtime,rawPlain);
            if(runtime.hwhelper()!=null){
                runtime.hwhelper().explosiveThingCooldown().onServerCooldownMessage(rawPlain,System.currentTimeMillis());
            }
        }
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled)return message;
        Settings.BetterChat cfg=runtime.settings().betterChat;
        String norm=BetterChatLogic.normalizeMessage(rawPlain);
        int stackCount=1;
        if(cfg.stackDuplicates&&!norm.isEmpty()&&chatObj instanceof dev.nightclient.platform.mixin.ChatLinesAccessor){
            dev.nightclient.platform.mixin.ChatLinesAccessor access=(dev.nightclient.platform.mixin.ChatLinesAccessor)chatObj;
            BetterChatLogic.StackMatch match=chatDedup.record(rawPlain,null);
            if(match.count>1){
                List<?> all=access.nightclient$allMessages();
                if(all!=null&&!all.isEmpty()){
                    int limit=Math.min(all.size(),14);
                    for(int i=0;i<limit;i++){
                        String existing=BetterChatLogic.normalizeMessage(extractMessageText(all.get(i)));
                        if(existing.equals(norm)){
                            int prevScroll=access.nightclient$scrollPosition();
                            List<?> prevTrimmed=access.nightclient$visibleLines();
                            int prevTrimmedSize=prevTrimmed!=null?prevTrimmed.size():0;
                            int removedBelow=-1;
                            int fallbackBelow=0;
                            if(prevScroll>0&&prevTrimmed!=null&&!prevTrimmed.isEmpty()){
                                int pos=0,seen=0;
                                while(pos<prevTrimmedSize&&seen<14){
                                    int start=pos;
                                    pos++;
                                    while(pos<prevTrimmedSize&&!isLineEndOfEntry(prevTrimmed.get(pos)))pos++;
                                    int below=Math.max(0,Math.min(pos,prevScroll)-start);
                                    if(seen==i)fallbackBelow=below;
                                    StringBuilder joined=new StringBuilder();
                                    for(int k=pos-1;k>=start;k--){
                                        String part=extractMessageText(prevTrimmed.get(k));
                                        if(part!=null&&!part.isEmpty()){
                                            if(joined.length()>0&&joined.charAt(joined.length()-1)!=' '&&part.charAt(0)!=' ')joined.append(' ');
                                            joined.append(part);
                                        }
                                    }
                                    if(BetterChatLogic.normalizeMessage(joined.toString()).equals(norm)){
                                        removedBelow=below;
                                        break;
                                    }
                                    seen++;
                                }
                            }
                            if(removedBelow<0)removedBelow=fallbackBelow;
                            all.remove(i);
                            access.nightclient$rescaleChat();
                            if(prevScroll>0&&chatObj instanceof net.minecraft.client.gui.components.ChatComponent){
                                List<?> afterTrimmed=access.nightclient$visibleLines();
                                int afterTrimmedSize=afterTrimmed!=null?afterTrimmed.size():0;
                                if(afterTrimmedSize>=prevTrimmedSize)removedBelow=0;
                                else removedBelow=Math.min(removedBelow,prevTrimmedSize-afterTrimmedSize);
                                int restoreScroll=Math.max(1,prevScroll-removedBelow);
                                ((net.minecraft.client.gui.components.ChatComponent)chatObj).scrollChat(restoreScroll);
                            }
                            stackCount=match.count;
                            break;
                        }
                    }
                }
            }
        }
        if(cfg.animation&&chatObj instanceof dev.nightclient.platform.mixin.ChatLinesAccessor){
            dev.nightclient.platform.mixin.ChatLinesAccessor access=(dev.nightclient.platform.mixin.ChatLinesAccessor)chatObj;
            float hs=Math.max(0.5f,Math.min(2.0f,cfg.scale));
            float lineStep=Math.max(8f,(float)(@@CHAT_LINE_HEIGHT@@*Math.max(0.25,access.nightclient$chatScale()))*hs);
            chatSlideOffset=Math.min(lineStep*3.5f,chatSlideOffset+lineStep);
        }
        if(!cfg.timestamps&&stackCount<=1)return message;
        net.minecraft.network.chat.MutableComponent out=net.minecraft.network.chat.Component.nullToEmpty("").copy();
        if(cfg.timestamps){
            String ts=BetterChatLogic.formatTimestamp(System.currentTimeMillis(),cfg.timestampSeconds);
            String inner=ts.length()>=4?ts.substring(1,ts.length()-2):ts.trim();
            out.append(net.minecraft.network.chat.Component.nullToEmpty("§8[§7"+inner+"§8] "));
        }
        out.append(message.copy());
        if(stackCount>1){
            out.append(net.minecraft.network.chat.Component.nullToEmpty(" §8[§7x"+stackCount+"§8]"));
        }
        return out;
    }
    private static int lineAddedTime(Object entry){
        if(entry==null)return -1;
        @@LINE_ADDED_TIME_BODY@@
    }
    private static boolean isLineEndOfEntry(Object entry){
        if(entry==null)return true;
        @@LINE_END_OF_ENTRY_BODY@@
    }
    public static boolean beginBetterChatRender(@@CONTEXT@@ graphics,Object chatObj,int tickCount){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled||graphics==null){
            chatCardActive=false;chatSlideOffset=0f;chatTransformActive=false;chatClipActive=false;
            return false;
        }
        Settings.BetterChat cfg=runtime.settings().betterChat;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.options==null||(mc.options.chatVisibility()!=null&&mc.options.chatVisibility().get()==net.minecraft.world.entity.player.ChatVisiblity.HIDDEN)){
            chatCardActive=false;chatSlideOffset=0f;chatBoxH=0f;chatBoxW=0f;chatBoxAlpha=0f;chatTransformActive=false;chatClipActive=false;
            return false;
        }
        int screenW=mc.getWindow().getGuiScaledWidth();
        int screenH=mc.getWindow().getGuiScaledHeight();
        long now=System.nanoTime();
        float dt=chatLastRenderNanos==0L?0.016f:(float)Math.max(0.0,Math.min(0.1,(now-chatLastRenderNanos)*1e-9));
        chatLastRenderNanos=now;
        chatSlideOffset=cfg.animation?BetterChatLogic.advanceSlideOffset(chatSlideOffset,dt,cfg.animationSpeed):0f;
        boolean drawCard="rounded".equals(cfg.backgroundStyle)||"compact".equals(cfg.backgroundStyle);
        float[] anchor=BetterChatLogic.computeHudAnchor(cfg.anchorX,cfg.anchorY,cfg.offsetX,cfg.offsetY,cfg.scale,screenW,screenH);
        float hudScale=anchor[2];
        double vanillaScale=1.0;
        int lineH=9;
        int chatWidth=320;
        int visibleCount=0;
        float maxAlpha=0f;
        int maxTextW=0;
        boolean compact="compact".equals(cfg.backgroundStyle);
        if(chatObj instanceof dev.nightclient.platform.mixin.ChatLinesAccessor){
            dev.nightclient.platform.mixin.ChatLinesAccessor access=(dev.nightclient.platform.mixin.ChatLinesAccessor)chatObj;
            List<?> lines=access.nightclient$visibleLines();
            vanillaScale=access.nightclient$chatScale();
            lineH=@@CHAT_LINE_HEIGHT@@;
            chatWidth=access.nightclient$chatWidth();
            int maxLines=access.nightclient$linesPerPage();
            int scroll=Math.max(0,access.nightclient$scrollPosition());
            boolean focused=access.nightclient$chatFocused();
            if(lines!=null&&!lines.isEmpty()&&vanillaScale>0&&maxLines>0){
                int count=Math.min(lines.size()-scroll,maxLines);
                for(int i=0;i<count;i++){
                    Object entry=lines.get(i+scroll);
                    float lineAlpha=1f;
                    if(!focused){
                        int added=lineAddedTime(entry);
                        if(added>=0){
                            int age=tickCount-added;
                            if(age>=200)continue;
                            double t=Math.max(0.0,Math.min(1.0,(1.0-age/200.0)*10.0));
                            lineAlpha=(float)(t*t);
                        }
                    }
                    if(lineAlpha<=0.01f)continue;
                    visibleCount++;
                    if(lineAlpha>maxAlpha)maxAlpha=lineAlpha;
                    if(drawCard&&mc.font!=null){
                        int w=measureLineWidth(mc.font,entry);
                        if(w>maxTextW)maxTextW=w;
                    }
                }
            }
        }
        float[] card=BetterChatLogic.computeCardBounds(
            anchor[0],anchor[1],hudScale,vanillaScale,chatWidth,maxTextW,visibleCount,lineH,compact,drawCard,screenW,screenH);
        chatHudScale=hudScale;
        chatTextOriginX=card[4];
        chatTextOriginBottomY=card[5];
        chatClipActive=false;
        if(drawCard){
            if(visibleCount>0&&maxAlpha>0.02f){
                float rate=14f*Math.max(0.5f,cfg.animationSpeed);
                float targetW=card[2],targetH=card[3];
                chatBoxH=targetH>chatBoxH?targetH:BetterChatLogic.smoothApproach(chatBoxH,targetH,dt,rate);
                chatBoxW=targetW>chatBoxW?targetW:BetterChatLogic.smoothApproach(chatBoxW,targetW,dt,rate);
                chatBoxAlpha=BetterChatLogic.smoothApproach(chatBoxAlpha,maxAlpha,dt,16f);
                float maxScreenW=Math.max(48f,screenW-4f);
                float clampedBottomY=Math.max(18f,Math.min(screenH-2f,anchor[1]));
                float renderW=Math.min(Math.max(chatBoxW,targetW),maxScreenW);
                float renderH=Math.min(Math.max(chatBoxH,targetH),Math.max(16f,clampedBottomY-2f));
                float renderBx=Math.max(2f,Math.min(anchor[0],screenW-renderW-2f));
                float renderBy=Math.max(2f,clampedBottomY-renderH);
                chatTextOriginX=renderBx+6f*hudScale;
                chatTextOriginBottomY=clampedBottomY-4f*hudScale;
                chatCardActive=cfg.blur&&cfg.backgroundOpacity>0.02f&&chatBoxAlpha>0.03f;
                @@FLUSH_GUI@@
                NativeCanvas canvas=new NativeCanvas(graphics,screenW,screenH);
                try{runtime.renderBetterChatBackdrop(canvas,renderBx,renderBy,renderW,renderH,chatBoxAlpha);}
                finally{canvas.finish();}
                chatClipX1=(int)Math.floor(renderBx);
                chatClipY1=(int)Math.floor(renderBy);
                chatClipX2=(int)Math.ceil(renderBx+renderW);
                chatClipY2=(int)Math.ceil(renderBy+renderH);
                chatClipActive=(chatClipX2>chatClipX1+2&&chatClipY2>chatClipY1+2);
            }else{
                chatBoxAlpha=BetterChatLogic.smoothApproach(chatBoxAlpha,0f,dt,16f);
                if(chatBoxAlpha<=0.02f){chatBoxH=0f;chatBoxW=0f;chatBoxAlpha=0f;chatCardActive=false;}
            }
        }else{
            chatCardActive=false;chatBoxH=0f;chatBoxW=0f;chatBoxAlpha=0f;
        }
        chatTransformActive=true;
        chatLastOriginValid=true;
        float vanillaTextX=betterChatVanillaTextX(vanillaScale);
        float vanillaBottomY=screenH-40f;
        @@BETTER_CHAT_PUSH_TRANSFORM@@
        return true;
    }
    public static void endBetterChatRender(@@CONTEXT@@ graphics){
        if(!chatTransformActive||graphics==null)return;
        @@BETTER_CHAT_POP_TRANSFORM@@
        chatTransformActive=false;
        chatClipActive=false;
    }
    public static int modifyBetterChatFill(int x1,int y1,int x2,int y2,int color){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled)return color;
        Settings.BetterChat cfg=runtime.settings().betterChat;
        int w=Math.abs(x2-x1);
        if(w<=4){
            if(x1<0&&cfg.hideSignatureBar)return 0;
            return color;
        }
        if("transparent".equals(cfg.backgroundStyle)||"rounded".equals(cfg.backgroundStyle)||"compact".equals(cfg.backgroundStyle))return 0;
        int alpha=(color>>>24)&255;
        if(alpha==0)return 0;
        int scaled=Math.max(0,Math.min(255,Math.round(alpha*(cfg.backgroundOpacity/0.5f))));
        return (scaled<<24)|(color&0x00ffffff);
    }
    public static boolean handleChatCopyClick(Object screen,double mouseX,double mouseY,int button){
        Minecraft mc=Minecraft.getInstance();
        boolean trigger=button==1||(button==0&&@@SHIFT_DOWN@@);
        if(!trigger)return false;
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled||!runtime.settings().betterChat.copyOnClick)return false;
        if(mc.gui==null||mc.player==null)return false;
        Object chat=@@CHAT_COMPONENT@@;
        if(!(chat instanceof dev.nightclient.platform.mixin.ChatLinesAccessor))return false;
        dev.nightclient.platform.mixin.ChatLinesAccessor access=(dev.nightclient.platform.mixin.ChatLinesAccessor)chat;
        double scale=access.nightclient$chatScale();
        double[] mapped=unmapBetterChatPointer(chat,mouseX,mouseY);
        double vx=mapped[0],vy=mapped[1];
        float vanillaTextX=betterChatVanillaTextX(scale);
        double maxSpan=Math.ceil(access.nightclient$chatWidth()/Math.max(0.01,scale))*scale+16.0;
        if(scale<=0||vx<vanillaTextX-8||vx>vanillaTextX+maxSpan)return false;
        List<?> messages=access.nightclient$visibleLines();
        if(messages==null||messages.isEmpty())return false;
        int index=ChatCoordinateParser.clickedLine(vy,mc.getWindow().getGuiScaledHeight(),scale,
            @@CHAT_LINE_HEIGHT@@,access.nightclient$linesPerPage(),access.nightclient$scrollPosition(),messages.size());
        if(index<0||index>=messages.size())return false;
        int top=index;
        while(top+1<messages.size()&&!isLineEndOfEntry(messages.get(top+1)))top++;
        int bottom=index;
        while(bottom>0&&!isLineEndOfEntry(messages.get(bottom)))bottom--;
        StringBuilder full=new StringBuilder();
        for(int i=top;i>=bottom;i--){
            String part=extractMessageText(messages.get(i));
            if(part!=null&&!part.isEmpty()){
                if(full.length()>0&&full.charAt(full.length()-1)!=' '&&part.charAt(0)!=' ')full.append(' ');
                full.append(part);
            }
        }
        String clean=BetterChatLogic.cleanForCopy(full.toString());
        if(clean.isEmpty())return false;
        mc.keyboardHandler.setClipboard(clean);
        chatToastText=dev.nightclient.i18n.I18n.text(runtime.settings().language,"betterChat.copied_toast");
        chatToastNanos=System.nanoTime();
        return true;
    }
    public static void onChatScreenInit(Object screen){
        chatJustSubmitted=false;
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled||!runtime.settings().betterChat.keepDraft)return;
        if(savedChatDraft==null||savedChatDraft.isEmpty())return;
        if(!(screen instanceof dev.nightclient.platform.mixin.ChatScreenAccessor))return;
        net.minecraft.client.gui.components.EditBox input=((dev.nightclient.platform.mixin.ChatScreenAccessor)screen).nightclient$input();
        if(input!=null&&input.getValue().isEmpty()){
            input.setValue(savedChatDraft);
        }
    }
    public static void onChatScreenRemoved(Object screen){
        if(chatJustSubmitted){chatJustSubmitted=false;savedChatDraft="";return;}
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("betterChat")||runtime==null||runtime.settings().betterChat==null||!runtime.settings().betterChat.enabled||!runtime.settings().betterChat.keepDraft){
            savedChatDraft="";return;
        }
        if(!(screen instanceof dev.nightclient.platform.mixin.ChatScreenAccessor))return;
        if(FeatureBridge.maskingChatPassword()){savedChatDraft="";return;}
        net.minecraft.client.gui.components.EditBox input=((dev.nightclient.platform.mixin.ChatScreenAccessor)screen).nightclient$input();
        if(input!=null){
            String val=input.getValue();
            savedChatDraft=val==null?"":val;
        }
    }
    public static void clearChatDraft(){
        savedChatDraft="";
        chatJustSubmitted=true;
    }
    public static boolean handleChatCoordinateClick(Object screen,double mouseX,double mouseY,int button){
        if(button!=0)return false;
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("waypoints")||runtime==null||runtime.settings().waypoints==null||!runtime.settings().waypoints.chatCoordinates)return false;
        Minecraft mc=Minecraft.getInstance();
        if(mc.gui==null||mc.player==null)return false;
        Object chat=@@CHAT_COMPONENT@@;
        if(chat==null)return false;
        dev.nightclient.platform.mixin.ChatLinesAccessor access=(dev.nightclient.platform.mixin.ChatLinesAccessor)chat;
        double scale=access.nightclient$chatScale();
        double[] mapped=unmapBetterChatPointer(chat,mouseX,mouseY);
        double vx=mapped[0],vy=mapped[1];
        float vanillaTextX=betterChatVanillaTextX(scale);
        if(scale<=0 || (vx-vanillaTextX)/scale<0)return false;
        List<?> messages=access.nightclient$visibleLines();
        if(messages==null)return false;
        int index=ChatCoordinateParser.clickedLine(vy,mc.getWindow().getGuiScaledHeight(),scale,
            @@CHAT_LINE_HEIGHT@@,access.nightclient$linesPerPage(),access.nightclient$scrollPosition(),messages.size());
        if(index<0)return false;
        String text=extractMessageText(messages.get(index));
        if(text==null||text.isEmpty())return false;
        double localX=(vx-vanillaTextX)/scale;
        int character=0;
        while(character<text.length() && mc.font.width(text.substring(0,character+1))<=localX)character++;
        if(character>=text.length())return false;
        double[] coords=ChatCoordinateParser.parseAt(text,mc.player.getY(),character);
        if(coords==null)return false;
        GameBridge.openWaypointCreateAt(coords[0],coords[1],coords[2]);
        return true;
    }
    private static String extractFormattedSeq(net.minecraft.util.FormattedCharSequence seq){
        if(seq==null)return "";
        final StringBuilder sb=new StringBuilder();
        seq.accept((idx,st,cp)->{sb.appendCodePoint(cp);return true;});
        return sb.toString();
    }
    private static String extractMessageText(Object entry){
        if(entry==null)return "";
        if(entry instanceof net.minecraft.network.chat.Component)return ((net.minecraft.network.chat.Component)entry).getString();
        if(entry instanceof String)return (String)entry;
        if(entry instanceof net.minecraft.util.FormattedCharSequence)return extractFormattedSeq((net.minecraft.util.FormattedCharSequence)entry);
        @@EXTRACT_GUI_MESSAGE_TEXT@@
        return "";
    }
    public static long glintMillis(){
        long now=System.currentTimeMillis();
        ClientRuntime runtime=ClientRuntime.get();
        Settings.EnchantGlint cfg=runtime==null?null:runtime.settings().enchantGlint;
        if(FeaturePolicy.isBlocked("enchantGlint")||cfg==null||!cfg.enabled){
            glintLastRealMs=now;
            glintAccumMillis=now;
            return now;
        }
        if(glintLastRealMs==0L){
            glintLastRealMs=now;
            glintAccumMillis=now;
        }else{
            long dt=Math.max(0L,Math.min(250L,now-glintLastRealMs));
            glintLastRealMs=now;
            glintAccumMillis+=dt*(double)Math.max(0.1f,cfg.speed);
        }
        return (long)glintAccumMillis;
    }
    private static void syncEnchantGlint(Minecraft mc,ClientRuntime runtime){
        if(mc==null||mc.getTextureManager()==null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        Settings.EnchantGlint cfg=runtime==null?null:runtime.settings().enchantGlint;
        String[] paths=new String[]{@@GLINT_TEXTURE_PATHS@@};
        if(FeaturePolicy.isBlocked("enchantGlint")||cfg==null||!cfg.enabled){
            if(glintActiveOverride){
                for(String p:paths){
                    try{mc.getTextureManager().release(parseWorldId(p));}catch(Throwable ignored){}
                }
                glintTextures.clear();
                glintActiveOverride=false;
                glintLastIntensity=-1f;
            }
            return;
        }
        Object rm=mc.getResourceManager();
        if(rm!=glintLastResourceManager){
            glintBasePixels.clear();
            glintBaseDims.clear();
            glintTextures.clear();
            glintLastResourceManager=rm;
            glintLastIntensity=-1f;
        }
        int themeAccent=runtime.settings().theme!=null?runtime.settings().theme.accent:0xff7c5cff;
        int targetColor=EnchantGlintLogic.resolveGlintColor(cfg,themeAccent,ClientRuntime.nowSeconds());
        float intensity=Math.max(0f,Math.min(1.5f,cfg.intensity));
        boolean needsCheck=false;
        for(String p:paths){
            net.minecraft.client.renderer.texture.DynamicTexture dt=glintTextures.get(p);
            if(dt==null||mc.getTextureManager().getTexture(parseWorldId(p))!=dt){needsCheck=true;break;}
        }
        if(!needsCheck&&targetColor==glintLastColor&&Math.abs(intensity-glintLastIntensity)<0.005f)return;
        glintLastColor=targetColor;
        glintLastIntensity=intensity;
        glintLastUploadMs=System.currentTimeMillis();
        float cr=((targetColor>>>16)&255)/255f;
        float cg=((targetColor>>>8)&255)/255f;
        float cb=(targetColor&255)/255f;
        for(String path:paths){
            try{
                @@COSMETICS_IDENTIFIER@@ id=parseWorldId(path);
                int[] base=glintBasePixels.get(path);
                int[] dims=glintBaseDims.get(path);
                if(base==null||dims==null){
                    try(java.io.InputStream in=@@OPEN_RESOURCE_STREAM@@){
                        com.mojang.blaze3d.platform.NativeImage src=com.mojang.blaze3d.platform.NativeImage.read(in);
                        try{
                            int w=src.getWidth(),h=src.getHeight();
                            base=new int[w*h];
                            dims=new int[]{w,h};
                            for(int y=0;y<h;y++){
                                int row=y*w;
                                for(int x=0;x<w;x++){
                                    base[row+x]=@@NATIVE_GET_ARGB@@;
                                }
                            }
                            glintBasePixels.put(path,base);
                            glintBaseDims.put(path,dims);
                        }finally{src.close();}
                    }
                }
                int w=dims[0],h=dims[1];
                boolean hide=intensity<=0.01f;
                net.minecraft.client.renderer.texture.DynamicTexture cachedDyn=glintTextures.get(path);
                net.minecraft.client.renderer.texture.AbstractTexture existing=mc.getTextureManager().getTexture(id);
                if(cachedDyn!=null&&existing==cachedDyn){
                    com.mojang.blaze3d.platform.NativeImage image=cachedDyn.getPixels();
                    if(image!=null&&image.getWidth()==w&&image.getHeight()==h){
                        fillGlintImage(image,base,w,h,hide,cr,cg,cb,intensity);
                        cachedDyn.upload();
                        glintActiveOverride=true;
                        continue;
                    }
                }
                com.mojang.blaze3d.platform.NativeImage image=new com.mojang.blaze3d.platform.NativeImage(w,h,false);
                boolean owned=false;
                try{
                    fillGlintImage(image,base,w,h,hide,cr,cg,cb,intensity);
                    net.minecraft.client.renderer.texture.DynamicTexture dyn=@@GLINT_MAKE_TEXTURE@@;
                    owned=true;
                    dyn.upload();
                    mc.getTextureManager().register(id,dyn);
                    glintTextures.put(path,dyn);
                    glintActiveOverride=true;
                }finally{
                    if(!owned)image.close();
                }
            }catch(Throwable ignored){}
        }
    }
    private static void fillGlintImage(com.mojang.blaze3d.platform.NativeImage image,int[] base,int w,int h,boolean hide,float cr,float cg,float cb,float intensity){
        for(int y=0;y<h;y++){
            int row=y*w;
            for(int x=0;x<w;x++){
                int pixel;
                if(hide){
                    pixel=0x00000000;
                }else{
                    int orig=base[row+x];
                    int oa=(orig>>>24)&255;
                    int or=(orig>>>16)&255;
                    int og=(orig>>>8)&255;
                    int ob=orig&255;
                    float lum=Math.max(or,Math.max(og,ob))/255f;
                    float boost=lum*intensity;
                    int nr=Math.max(0,Math.min(255,Math.round(cr*boost*255f)));
                    int ng=Math.max(0,Math.min(255,Math.round(cg*boost*255f)));
                    int nb=Math.max(0,Math.min(255,Math.round(cb*boost*255f)));
                    int na=Math.max(0,Math.min(255,Math.round(oa*Math.min(1f,intensity))));
                    pixel=(na<<24)|(nr<<16)|(ng<<8)|nb;
                }
                @@COSMETICS_SET_PIXEL@@
            }
        }
    }
    private static @@COSMETICS_IDENTIFIER@@ parseWorldId(String id){
        return @@COSMETICS_IDENTIFIER_PARSE@@;
    }
    private static void notifyExplosiveThingExplosion(ClientRuntime runtime,double ex,double ey,double ez,long nowMs){
        if(runtime==null||runtime.hwhelper()==null)return;
        HwPvpAndEventsLogic.ExplosiveThingCooldownTracker tracker=runtime.hwhelper().explosiveThingCooldown();
        if(!tracker.hasPending())return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.player==null)return;
        tracker.onNearbyExplosion(ex,ey,ez,mc.player.getX(),mc.player.getY(),mc.player.getZ(),nowMs);
    }
    public static void onExplosionPacket(net.minecraft.network.protocol.game.ClientboundExplodePacket packet){
        if(packet==null)return;
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null)return;
        boolean trackHwExp=runtime.hwhelper()!=null&&runtime.hwhelper().explosiveThingCooldown().hasPending();
        if(!trackHwExp)return;
        try{
            @@EXPLODE_PACKET_BODY@@
        }catch(Throwable ignored){}
    }
    private static void drawCornerBox(dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,AABB b,int color,int fill,float width){
        if((fill>>>24)!=0)drawBox(out,view,b,false,0,fill,width);
        double sx=Math.min(0.28,(b.maxX-b.minX)*0.28);
        double sy=Math.min(0.28,(b.maxY-b.minY)*0.28);
        double sz=Math.min(0.28,(b.maxZ-b.minZ)*0.28);
        double[] xs={b.minX,b.maxX},ys={b.minY,b.maxY},zs={b.minZ,b.maxZ};
        for(int xi=0;xi<2;xi++)for(int yi=0;yi<2;yi++)for(int zi=0;zi<2;zi++){
            double x=xs[xi],y=ys[yi],z=zs[zi];
            double dx=xi==0?sx:-sx,dy=yi==0?sy:-sy,dz=zi==0?sz:-sz;
            dev.nightclient.renderer.WorldRibbon.line(out,view,x,y,z,x+dx,y,z,width,color);
            dev.nightclient.renderer.WorldRibbon.line(out,view,x,y,z,x,y+dy,z,width,color);
            dev.nightclient.renderer.WorldRibbon.line(out,view,x,y,z,x,y,z+dz,width,color);
        }
    }
    private static void drawWorldRing(dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,double cx,double cy,double cz,double radius,float width,int color,int segments){
        dev.nightclient.renderer.WorldRibbon.groundRing(out,view,cx,cy,cz,radius,width,color,segments);
    }
    private static void drawWorldDisc(dev.nightclient.renderer.WorldRibbon.Quads out,double cx,double cy,double cz,double radius,int fillColor,int segments){
        dev.nightclient.renderer.WorldRibbon.groundDisc(out,cx,cy,cz,radius,fillColor,segments);
    }
    private static void drawEspCylinderWall(dev.nightclient.renderer.WorldRibbon.Quads out,double cx,double minY,double maxY,double cz,double radius,int fillColor,int segments){
        if((fillColor>>>24)==0||radius<=0.01||maxY<=minY)return;
        int n=Math.max(12,Math.min(72,segments));
        double step=(Math.PI*2.0)/n;
        double px=cx+radius,pz=cz;
        for(int i=1;i<=n;i++){
            double a=i*step;
            double nx=cx+Math.cos(a)*radius;
            double nz=cz+Math.sin(a)*radius;
            out.quad(px,minY,pz,nx,minY,nz,nx,maxY,nz,px,maxY,pz,fillColor);
            px=nx;pz=nz;
        }
    }
    private static void drawEspCylinderRibs(dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,double cx,double minY,double maxY,double cz,double radius,float lineWidth,int strokeColor,int ribs){
        if((strokeColor>>>24)==0||radius<=0.01||maxY<=minY||ribs<=0)return;
        double step=(Math.PI*2.0)/ribs;
        for(int i=0;i<ribs;i++){
            double a=i*step;
            double x=cx+Math.cos(a)*radius;
            double z=cz+Math.sin(a)*radius;
            dev.nightclient.renderer.WorldRibbon.line(out,view,x,minY,z,x,maxY,z,lineWidth,strokeColor);
        }
    }
    private static void drawEspCircleLine(dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,double cx,double y,double cz,double radius,float lineWidth,int strokeColor,int segments){
        if((strokeColor>>>24)==0||radius<=0.01)return;
        int n=Math.max(16,Math.min(72,segments));
        double step=(Math.PI*2.0)/n;
        double px=cx+radius,pz=cz;
        for(int i=1;i<=n;i++){
            double a=i*step;
            double nx=cx+Math.cos(a)*radius;
            double nz=cz+Math.sin(a)*radius;
            dev.nightclient.renderer.WorldRibbon.line(out,view,px,y,pz,nx,y,nz,lineWidth,strokeColor);
            px=nx;pz=nz;
        }
    }
    static boolean hasWorldOverlays(){
        Policy current=policy;
        return current.blockOverlay||current.hwHelperEsp||CustomModelBridge.hasActiveTargetEspRibbons()||CustomModelBridge.hasActiveKillEffectRibbons();
    }
    static dev.nightclient.renderer.WorldRibbon.View worldRibbonView(Minecraft mc){
        @@WORLD_RIBBON_VIEW@@
    }
    static void emitWorldOverlays(dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,float delta){
        Minecraft mc=Minecraft.getInstance();
        ClientRuntime runtime=ClientRuntime.get();
        if(mc==null||mc.level==null||mc.player==null||runtime==null)return;
        emitBlockOverlay(mc,runtime,out,view);
        emitHwHelperEsp(mc,runtime,out,view,delta);
        CustomModelBridge.emitTargetEspRibbons(out,view);
        CustomModelBridge.emitKillEffectRibbons(out,view);
    }
    private static boolean isEligibleKillTarget(Minecraft mc,LivingEntity e,Settings.KillEffects cfg){
        if(e==null||mc==null||mc.player==null||e==mc.player)return false;
        if(e instanceof net.minecraft.world.entity.decoration.ArmorStand)return false;
        if(e instanceof Player)return cfg.players;
        return cfg.mobs;
    }
    private static void snapshotKillTrack(Minecraft mc,KillVictimTrack tr,LivingEntity e,long now){
        tr.entityRef=e;
        tr.x=e.getX();tr.y=e.getY();tr.z=e.getZ();
        tr.groundY=sampleSolidGroundY(mc,tr.x,tr.y,tr.z);
        tr.bbH=e.getBbHeight();
        tr.yaw=e.yBodyRot;
        tr.lastHp=e.getHealth()+e.getAbsorptionAmount();
        tr.lastSeenNanos=now;
    }
    private static int sampleGroundBlockRgb(Minecraft mc,double x,double groundY,double z){
        if(mc==null||mc.level==null)return 0x5C5242;
        try{
            BlockPos bp=BlockPos.containing(x,groundY-0.5,z);
            BlockState st=mc.level.getBlockState(bp);
            if(st!=null&&!st.isAir()){
                int col=st.getMapColor(mc.level,bp).col;
                if(col!=0)return col&0xFFFFFF;
            }
        }catch(Throwable ignored){}
        return 0x5C5242;
    }
    private static void tickPendingDroneBlasts(Minecraft mc,long now){
        if(pendingDroneBlasts.isEmpty()||mc==null||mc.level==null)return;
        for(int i=pendingDroneBlasts.size()-1;i>=0;i--){
            PendingDroneBlast b=pendingDroneBlasts.get(i);
            if(now>=b.smokeUntilNanos){pendingDroneBlasts.remove(i);continue;}
            if(!b.burstFired&&now>=b.impactAtNanos){
                b.burstFired=true;
                spawnRealDroneBlockDebris(mc,b);
            }else if(b.burstFired){
                b.smokeTick++;
                // Gentle lingering smoke wisps rising out of the scorched blast crater for 14 seconds!
                if((b.smokeTick&3)==0){
                    double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                    double rad=killParticleRng.nextDouble()*1.15*b.scale;
                    double sx=b.x+Math.cos(ang)*rad;
                    double sz=b.z+Math.sin(ang)*rad;
                    try{
                        mc.level.addParticle(
                            (b.smokeTick%8==0)?net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE:net.minecraft.core.particles.ParticleTypes.SMOKE,
                            true,false,sx,b.groundY+0.12,sz,
                            (killParticleRng.nextDouble()-0.5)*0.025,
                            0.045+killParticleRng.nextDouble()*0.035,
                            (killParticleRng.nextDouble()-0.5)*0.025);
                        if(now-b.impactAtNanos<4_500_000_000L&&(b.smokeTick%12==0)){
                            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA,
                                true,false,sx,b.groundY+0.15,sz,0.0,0.08,0.0);
                        }
                    }catch(Throwable ignored){}
                }
            }
        }
    }
    private static void spawnRealDroneBlockDebris(Minecraft mc,PendingDroneBlast b){
        if(mc==null||mc.level==null)return;
        List<BlockState> realBlocks=new ArrayList<BlockState>(32);
        BlockPos.MutableBlockPos bp=new BlockPos.MutableBlockPos();
        int cx=(int)Math.floor(b.x);
        int cy=(int)Math.floor(b.groundY)-1;
        int cz=(int)Math.floor(b.z);
        for(int dx=-2;dx<=2;dx++){
            for(int dz=-2;dz<=2;dz++){
                if(dx*dx+dz*dz>5)continue;
                for(int dy=0;dy>=-1;dy--){
                    bp.set(cx+dx,cy+dy,cz+dz);
                    BlockState st=mc.level.getBlockState(bp);
                    if(st!=null&&!st.isAir()&&st.getFluidState().isEmpty()){
                        realBlocks.add(st);
                        break;
                    }
                }
            }
        }
        if(realBlocks.isEmpty()){
            realBlocks.add(net.minecraft.world.level.block.Blocks.COARSE_DIRT.defaultBlockState());
        }
        try{
            // Real Minecraft explosion fireball shock puffs right at ground zero
            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER,
                true,false,b.x,b.groundY+0.65,b.z,0.0,0.0,0.0);
            for(int k=0;k<6;k++){
                double ang=(k/6.0)*Math.PI*2.0+killParticleRng.nextDouble()*0.5;
                double rad=(0.45+killParticleRng.nextDouble()*0.85)*b.scale;
                mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.EXPLOSION,
                    true,false,b.x+Math.cos(ang)*rad,b.groundY+0.4+killParticleRng.nextDouble()*0.9,b.z+Math.sin(ang)*rad,
                    0.0,0.05,0.0);
            }
            // 76 REAL Minecraft textured block particles from the exact ground blocks at the blast site!
            for(int k=0;k<76;k++){
                BlockState st=realBlocks.get(killParticleRng.nextInt(realBlocks.size()));
                net.minecraft.core.particles.BlockParticleOption opt=
                    new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,st);
                double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                double rad=killParticleRng.nextDouble()*1.75*b.scale;
                double spd=(0.24+killParticleRng.nextDouble()*0.46)*b.scale;
                double px=b.x+Math.cos(ang)*rad;
                double py=b.groundY+0.12+killParticleRng.nextDouble()*0.45;
                double pz=b.z+Math.sin(ang)*rad;
                mc.level.addParticle(opt,true,false,px,py,pz,
                    Math.cos(ang)*spd,0.36+killParticleRng.nextDouble()*0.56,Math.sin(ang)*spd);
            }
            // Billowing crater smoke & fireburst particles
            for(int k=0;k<22;k++){
                double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                double rad=killParticleRng.nextDouble()*1.4*b.scale;
                mc.level.addParticle(
                    (k<10)?net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE:net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                    true,false,b.x+Math.cos(ang)*rad,b.groundY+0.25+killParticleRng.nextDouble()*0.6,b.z+Math.sin(ang)*rad,
                    Math.cos(ang)*0.11,0.11+killParticleRng.nextDouble()*0.15,Math.sin(ang)*0.11);
            }
            for(int k=0;k<26;k++){
                double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                double spd=(0.14+killParticleRng.nextDouble()*0.30)*b.scale;
                mc.level.addParticle(
                    (k%3==0)?net.minecraft.core.particles.ParticleTypes.LAVA:net.minecraft.core.particles.ParticleTypes.FLAME,
                    true,false,b.x+Math.cos(ang)*0.4,b.groundY+0.30,b.z+Math.sin(ang)*0.4,
                    Math.cos(ang)*spd,0.18+killParticleRng.nextDouble()*0.32,Math.sin(ang)*spd);
            }
        }catch(Throwable ignored){}
    }
    private static void tickAbyssVictimParticles(Minecraft mc,long now){
        if(abyssVictims.isEmpty()||mc==null||mc.level==null)return;
        for(int i=abyssVictims.size()-1;i>=0;i--){
            AbyssVictimEntry e=abyssVictims.get(i);
            float ageSec=(float)((now-e.startNanos)*1.0e-9)*e.speed;
            e.tickCount++;
            if(e.modeKind==AbyssVictimEntry.MODE_DRONE){
                // Frozen victim stays locked upright until the exact Drone impact millisecond!
                if(ageSec>=dev.nightclient.renderer.killeffects.KillEffectsEngine.DRONE_IMPACT_SEC){
                    abyssVictims.remove(i);
                }
                continue;
            }
            if(e.modeKind==AbyssVictimEntry.MODE_PYRE){
                float endT=dev.nightclient.renderer.killeffects.KillEffectsEngine.PYRE_BURN_END;
                if(ageSec>=endT+3.5f){abyssVictims.remove(i);continue;}
                try{
                    if(ageSec<endT){
                        float sY=dev.nightclient.renderer.killeffects.KillEffectsEngine.computePyreVictimScaleY(ageSec);
                        float sXZ=dev.nightclient.renderer.killeffects.KillEffectsEngine.computePyreVictimScaleXZ(ageSec);
                        float curH=Math.max(0.25f,e.bbH*sY);
                        // Continuous roaring flames, glowing sparks, ash & smoke stripping off the burning entity!
                        for(int k=0;k<5;k++){
                            double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                            double r=(0.12+killParticleRng.nextDouble()*0.32)*sXZ*e.scale;
                            double py=e.groundY+0.08+killParticleRng.nextDouble()*curH;
                            mc.level.addParticle(
                                (k<3)?net.minecraft.core.particles.ParticleTypes.FLAME:net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                                true,false,e.x+Math.cos(ang)*r,py,e.z+Math.sin(ang)*r,
                                Math.cos(ang)*0.035,0.06+killParticleRng.nextDouble()*0.07,Math.sin(ang)*0.035);
                        }
                        for(int k=0;k<4;k++){
                            double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                            double r=(0.10+killParticleRng.nextDouble()*0.36)*e.scale;
                            double py=e.groundY+0.10+killParticleRng.nextDouble()*curH;
                            mc.level.addParticle(
                                (k%2==0)?net.minecraft.core.particles.ParticleTypes.ASH:net.minecraft.core.particles.ParticleTypes.WHITE_ASH,
                                true,false,e.x+Math.cos(ang)*r,py,e.z+Math.sin(ang)*r,
                                (killParticleRng.nextDouble()-0.5)*0.05,0.08+killParticleRng.nextDouble()*0.08,(killParticleRng.nextDouble()-0.5)*0.05);
                        }
                        if((e.tickCount&1)==0){
                            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA,
                                true,false,e.x+(killParticleRng.nextDouble()-0.5)*0.35,e.groundY+curH*0.5,e.z+(killParticleRng.nextDouble()-0.5)*0.35,
                                0.0,0.09,0.0);
                        }
                    }else if(!e.burstFired){
                        e.burstFired=true;
                        for(int k=0;k<28;k++){
                            double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                            double r=killParticleRng.nextDouble()*0.55*e.scale;
                            mc.level.addParticle(
                                (k<12)?net.minecraft.core.particles.ParticleTypes.ASH:((k<20)?net.minecraft.core.particles.ParticleTypes.WHITE_ASH:net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE),
                                true,false,e.x+Math.cos(ang)*r,e.groundY+0.12+killParticleRng.nextDouble()*0.35,e.z+Math.sin(ang)*r,
                                Math.cos(ang)*0.06,0.07+killParticleRng.nextDouble()*0.09,Math.sin(ang)*0.06);
                        }
                    }else if((e.tickCount%4)==0){
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE,
                            true,false,e.x+(killParticleRng.nextDouble()-0.5)*0.6,e.groundY+0.08,e.z+(killParticleRng.nextDouble()-0.5)*0.6,
                            0.0,0.045,0.0);
                    }
                }catch(Throwable ignored){}
            }else{
                if(ageSec>=dev.nightclient.renderer.killeffects.KillEffectsEngine.ABYSS_SLAM_END+0.6f){
                    abyssVictims.remove(i);
                    continue;
                }
                try{
                    if(e.tickCount<=8){
                        // Dark void mist & soul wisps erupting as the pixel chasm tears open
                        for(int k=0;k<3;k++){
                            double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                            double r=(0.35+killParticleRng.nextDouble()*1.15)*e.scale;
                            mc.level.addParticle(
                                (k==0)?net.minecraft.core.particles.ParticleTypes.SQUID_INK:((k==1)?net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME:net.minecraft.core.particles.ParticleTypes.PORTAL),
                                true,false,e.x+Math.cos(ang)*r,e.groundY+0.12,e.z+Math.sin(ang)*r,
                                Math.cos(ang)*0.04,0.12+killParticleRng.nextDouble()*0.10,Math.sin(ang)*0.04);
                        }
                    }else if(ageSec<dev.nightclient.renderer.killeffects.KillEffectsEngine.ABYSS_DRAG_START&&(e.tickCount%3)==0){
                        // Metallic chain-latch sparks & dark wisps swirling around the hoisted victim
                        float offY=dev.nightclient.renderer.killeffects.KillEffectsEngine.computeAbyssVictimOffsetY(ageSec,e.bbH,e.scale);
                        double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT,
                            true,false,e.x+Math.cos(ang)*0.32,e.groundY+offY+e.bbH*0.55,e.z+Math.sin(ang)*0.32,
                            Math.cos(ang)*0.12,0.06,Math.sin(ang)*0.12);
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SQUID_INK,
                            true,false,e.x+Math.cos(ang)*0.55,e.groundY+0.10,e.z+Math.sin(ang)*0.55,
                            0.0,0.08,0.0);
                    }
                    if(!e.burstFired&&ageSec>=dev.nightclient.renderer.killeffects.KillEffectsEngine.ABYSS_DRAG_START){
                        e.burstFired=true;
                        for(int k=0;k<32;k++){
                            double ang=killParticleRng.nextDouble()*Math.PI*2.0;
                            double r=(0.25+killParticleRng.nextDouble()*1.05)*e.scale;
                            net.minecraft.core.particles.SimpleParticleType pt=(k%4==0)
                                ?net.minecraft.core.particles.ParticleTypes.SQUID_INK
                                :((k%4==1)?net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME
                                :((k%4==2)?net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE
                                :net.minecraft.core.particles.ParticleTypes.PORTAL));
                            mc.level.addParticle(pt,true,false,e.x+Math.cos(ang)*r,e.groundY+0.18,e.z+Math.sin(ang)*r,
                                Math.cos(ang)*0.09,0.16+killParticleRng.nextDouble()*0.22,Math.sin(ang)*0.09);
                        }
                    }
                }catch(Throwable ignored){}
            }
        }
    }
    public static boolean hasAbyssVictims(){
        return !abyssVictims.isEmpty();
    }
    public static boolean isRenderingAbyssVictim(){
        return renderingAbyssVictim;
    }
    public static void setRenderingAbyssVictim(boolean active){
        renderingAbyssVictim=active;
    }
    public static int snapshotAbyssVictims(AbyssVictimView[] out){
        if(abyssVictims.isEmpty()||out==null||out.length==0)return 0;
        long now=System.nanoTime();
        int count=0;
        for(int i=abyssVictims.size()-1;i>=0&&count<out.length;i--){
            AbyssVictimEntry e=abyssVictims.get(i);
            if(e==null||e.entity==null)continue;
            float ageSec=(float)((now-e.startNanos)*1.0e-9)*e.speed;
            if(e.modeKind==AbyssVictimEntry.MODE_DRONE){
                if(ageSec>=dev.nightclient.renderer.killeffects.KillEffectsEngine.DRONE_IMPACT_SEC){
                    continue;
                }
                AbyssVictimView v=out[count];
                if(v==null){v=new AbyssVictimView();out[count]=v;}
                v.entity=e.entity;
                v.x=e.x;
                v.y=e.groundY;
                v.z=e.z;
                v.yaw=e.yaw;
                v.scaleXZ=1.0f;
                v.scaleY=1.0f;
                v.onFire=false;
                v.redGlow=false;
                v.darkLit=false;
                count++;
            }else if(e.modeKind==AbyssVictimEntry.MODE_PYRE){
                if(ageSec>=dev.nightclient.renderer.killeffects.KillEffectsEngine.PYRE_BURN_END){
                    continue;
                }
                float offY=dev.nightclient.renderer.killeffects.KillEffectsEngine.computePyreVictimOffsetY(ageSec,e.scale);
                float shiv=dev.nightclient.renderer.killeffects.KillEffectsEngine.computePyreVictimShiver(ageSec);
                AbyssVictimView v=out[count];
                if(v==null){v=new AbyssVictimView();out[count]=v;}
                v.entity=e.entity;
                v.x=e.x+shiv;
                v.y=e.groundY+offY;
                v.z=e.z-shiv;
                v.yaw=e.yaw;
                // Natural proportions (ZERO cartoon pancake squashing!) & brief ignition flash only
                v.scaleXZ=dev.nightclient.renderer.killeffects.KillEffectsEngine.computePyreVictimScaleXZ(ageSec);
                v.scaleY=dev.nightclient.renderer.killeffects.KillEffectsEngine.computePyreVictimScaleY(ageSec);
                v.onFire=true;
                v.redGlow=(ageSec<0.28f);
                v.darkLit=false;
                count++;
            }else{
                if(ageSec>=dev.nightclient.renderer.killeffects.KillEffectsEngine.ABYSS_SLAM_END){
                    continue;
                }
                float offY=dev.nightclient.renderer.killeffects.KillEffectsEngine.computeAbyssVictimOffsetY(ageSec,e.bbH,e.scale);
                float shiv=dev.nightclient.renderer.killeffects.KillEffectsEngine.computeAbyssVictimShiver(ageSec);
                float sc=dev.nightclient.renderer.killeffects.KillEffectsEngine.computeAbyssVictimScale(ageSec);
                AbyssVictimView v=out[count];
                if(v==null){v=new AbyssVictimView();out[count]=v;}
                v.entity=e.entity;
                v.x=e.x+shiv;
                v.y=e.groundY+offY;
                v.z=e.z-shiv;
                v.yaw=e.yaw;
                v.scaleXZ=sc;
                v.scaleY=sc;
                v.onFire=false;
                v.redGlow=false;
                v.darkLit=true;
                count++;
            }
        }
        return count;
    }
    private static double sampleSolidGroundY(Minecraft mc,double x,double y,double z){
        if(mc==null||mc.level==null)return y;
        int bx=(int)Math.floor(x);
        int bz=(int)Math.floor(z);
        int startY=(int)Math.floor(y+0.25);
        BlockPos.MutableBlockPos bp=new BlockPos.MutableBlockPos();
        for(int dy=0;dy<=8;dy++){
            int cy=startY-dy;
            bp.set(bx,cy,bz);
            BlockState st=mc.level.getBlockState(bp);
            if(st!=null&&!st.isAir()&&st.getFluidState().isEmpty()){
                return cy+1.0;
            }
        }
        return y;
    }
    private static void resolveThemeAccents(Settings settings,int[] out){
        int primary=0x7C5CFF;
        int secondary=0x38D4FF;
        if(settings!=null&&settings.theme!=null){
            int ta=settings.theme.accent&0xFFFFFF;
            int ts=settings.theme.secondaryAccent&0xFFFFFF;
            primary=ta;
            if(ts!=ta){
                secondary=ts;
            }else{
                int r=(ta>>>16)&0xFF,g=(ta>>>8)&0xFF,b=ta&0xFF;
                int maxC=Math.max(r,Math.max(g,b)),minC=Math.min(r,Math.min(g,b));
                if(maxC-minC<18){
                    primary=(maxC>128)?0xE6ECFF:0x6E8CFF;
                    secondary=(maxC>128)?0x7AB8FF:0x38D4FF;
                }else{
                    int sr=Math.min(255,(int)(r*0.72f+b*0.34f+26));
                    int sg=Math.min(255,(int)(g*0.85f+r*0.16f+32));
                    int sb=Math.min(255,(int)(b*0.80f+g*0.28f+38));
                    secondary=(sr<<16)|(sg<<8)|sb;
                }
            }
        }
        out[0]=primary;out[1]=secondary;
    }
    private static void recordKillEffectAttack(Minecraft mc,ClientRuntime runtime,LivingEntity living){
        if(mc==null||mc.level==null||mc.player==null||runtime==null||living==null)return;
        Settings.KillEffects cfg=runtime.settings().killEffects;
        if(FeaturePolicy.isBlocked("killEffects")||cfg==null||!cfg.enabled)return;
        if(!isEligibleKillTarget(mc,living,cfg))return;
        long now=System.nanoTime();
        KillVictimTrack tr=killTrackedVictims.get(living.getId());
        if(tr==null){
            if(killTrackedVictims.size()>=24){
                Iterator<Integer> it=killTrackedVictims.keySet().iterator();
                if(it.hasNext()){it.next();it.remove();}
            }
            tr=new KillVictimTrack(living.getId(),living instanceof Player);
            killTrackedVictims.put(living.getId(),tr);
        }
        tr.lastAttackNanos=now;
        snapshotKillTrack(mc,tr,living,now);
    }
    private static void onKillEffectEntityDeath(LivingEntity victim,ClientRuntime runtime){
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.level==null||mc.player==null||victim==null||runtime==null)return;
        Settings.KillEffects cfg=runtime.settings().killEffects;
        if(FeaturePolicy.isBlocked("killEffects")||cfg==null||!cfg.enabled)return;
        if(!isEligibleKillTarget(mc,victim,cfg))return;
        long now=System.nanoTime();
        KillVictimTrack tr=killTrackedVictims.get(victim.getId());
        boolean ownKill=(tr!=null&&(now-tr.lastAttackNanos)<=3_200_000_000L)
            ||(victim.getKillCredit()==mc.player)
            ||(victim.getLastHurtByMob()==mc.player);
        if(cfg.onlyOwnKills&&!ownKill)return;
        double maxDistSq=(double)cfg.maxDistance*(double)cfg.maxDistance;
        if(distanceSquared(victim,mc.player)>maxDistSq)return;
        if(tr==null)tr=new KillVictimTrack(victim.getId(),victim instanceof Player);
        snapshotKillTrack(mc,tr,victim,now);
        fireKillEffectFromTrack(mc,runtime,cfg,tr,now);
    }
    private static void tickKillEffects(Minecraft mc,ClientRuntime runtime){
        long now=System.nanoTime();
        tickPendingDroneBlasts(mc,now);
        tickAbyssVictimParticles(mc,now);
        if(!hiddenCorpses.isEmpty()){
            for(int i=hiddenCorpses.size()-1;i>=0;i--){
                HiddenCorpseEntry hc=hiddenCorpses.get(i);
                if(hc.expiresNanos<=now){hiddenCorpses.remove(i);continue;}
                Entity dead=mc.level.getEntity(hc.entityId);
                if(dead!=null){
                    hc.x=dead.getX();hc.y=dead.getY();hc.z=dead.getZ();
                }
            }
        }
        if(!killTriggeredDedup.isEmpty()){
            Iterator<Map.Entry<Integer,Long>> dit=killTriggeredDedup.entrySet().iterator();
            while(dit.hasNext()){
                if(now-dit.next().getValue()>4_000_000_000L)dit.remove();
            }
        }
        Settings.KillEffects cfg=runtime.settings().killEffects;
        if(FeaturePolicy.isBlocked("killEffects")||cfg==null||!cfg.enabled){
            killTrackedVictims.clear();
            return;
        }
        double maxDistSq=(double)cfg.maxDistance*(double)cfg.maxDistance;
        // 1. Update tracked recently-attacked victims + detect death or server despawn-after-hit
        if(!killTrackedVictims.isEmpty()){
            Iterator<Map.Entry<Integer,KillVictimTrack>> it=killTrackedVictims.entrySet().iterator();
            while(it.hasNext()){
                KillVictimTrack tr=it.next().getValue();
                long sinceAtk=now-tr.lastAttackNanos;
                if(sinceAtk>3_200_000_000L){it.remove();continue;}
                Entity live=mc.level.getEntity(tr.entityId);
                if(live instanceof LivingEntity){
                    LivingEntity le=(LivingEntity)live;
                    snapshotKillTrack(mc,tr,le,now);
                    if(!le.isAlive()||le.getHealth()<=0f||le.deathTime>0){
                        if(distanceSquared(le,mc.player)<=maxDistSq){
                            fireKillEffectFromTrack(mc,runtime,cfg,tr,now);
                        }
                        it.remove();
                    }
                }else{
                    // Despawn-after-hit fallback (duel servers / FunTime / HolyWorld instant teleport on death)
                    double dx=tr.x-mc.player.getX(),dy=tr.y-mc.player.getY(),dz=tr.z-mc.player.getZ();
                    double dSq=dx*dx+dy*dy+dz*dz;
                    boolean recentEnough=sinceAtk<=2_200_000_000L;
                    boolean likelyKilled=(tr.lastHp<=9.0f)||(sinceAtk<=1_100_000_000L);
                    if(recentEnough&&likelyKilled&&dSq<=maxDistSq&&dSq<=(48.0*48.0)){
                        fireKillEffectFromTrack(mc,runtime,cfg,tr,now);
                    }
                    it.remove();
                }
            }
        }
        // 2. When onlyOwnKills is false, also catch nearby player deaths without prior attack
        if(!cfg.onlyOwnKills&&cfg.players){
            for(Player p:mc.level.players()){
                if(p==null||p==mc.player)continue;
                if((!p.isAlive()||p.getHealth()<=0f||p.deathTime>0)&&distanceSquared(p,mc.player)<=maxDistSq){
                    if(!killTriggeredDedup.containsKey(p.getId())){
                        KillVictimTrack tr=new KillVictimTrack(p.getId(),true);
                        snapshotKillTrack(mc,tr,p,now);
                        fireKillEffectFromTrack(mc,runtime,cfg,tr,now);
                    }
                }
            }
        }
    }
    private static String killEffectSoundKey(String mode){
        if("abyss".equals(mode)||"singularity".equals(mode)||"pyre".equals(mode)){
            return "nightclient:kill."+mode;
        }
        return "nightclient:kill.drone";
    }
    private static void playKillSound3D(Minecraft mc,Settings.KillEffects cfg,double x,double y,double z){
        if(mc==null||mc.getSoundManager()==null||cfg==null||!cfg.sound||cfg.soundVolume<=0.01f)return;
        try{
            float vol=Math.max(0.02f,Math.min(1.5f,cfg.soundVolume));
            float pitch=Math.max(0.55f,Math.min(1.85f,cfg.speed));
            @@COSMETICS_IDENTIFIER@@ id=GameBridge.identifier(killEffectSoundKey(cfg.mode));
            net.minecraft.sounds.SoundEvent ev=net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id);
            mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(
                ev,net.minecraft.sounds.SoundSource.MASTER,vol,pitch,
                net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom(),
                x,y,z));
        }catch(Throwable ignored){}
    }
    private static float[] sampleTerrainSurfaceGrid(Minecraft mc,double x,double groundY,double z,int[] outOrigin){
        int rad=dev.nightclient.renderer.killeffects.KillEffectsEngine.TERRAIN_GRID_RADIUS;
        int side=dev.nightclient.renderer.killeffects.KillEffectsEngine.TERRAIN_GRID_SIDE;
        int ox=(int)Math.floor(x)-rad;
        int oz=(int)Math.floor(z)-rad;
        outOrigin[0]=ox;
        outOrigin[1]=oz;
        float[] grid=new float[side*side];
        java.util.Arrays.fill(grid,Float.NaN);
        if(mc==null||mc.level==null)return grid;
        int baseY=(int)Math.floor(groundY)-1;
        BlockPos.MutableBlockPos bp=new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos bpAbove=new BlockPos.MutableBlockPos();
        for(int gz=0;gz<side;gz++){
            int wz=oz+gz;
            int row=gz*side;
            for(int gx=0;gx<side;gx++){
                int wx=ox+gx;
                for(int dy=2;dy>=-3;dy--){
                    int wy=baseY+dy;
                    bp.set(wx,wy,wz);
                    BlockState st=mc.level.getBlockState(bp);
                    if(st==null||st.isAir()||!st.getFluidState().isEmpty())continue;
                    net.minecraft.world.phys.shapes.VoxelShape shape=st.getCollisionShape(mc.level,bp);
                    if(shape.isEmpty())continue;
                    if(shape.min(net.minecraft.core.Direction.Axis.X)>0.125
                        ||shape.max(net.minecraft.core.Direction.Axis.X)<0.875
                        ||shape.min(net.minecraft.core.Direction.Axis.Z)>0.125
                        ||shape.max(net.minecraft.core.Direction.Axis.Z)<0.875){
                        continue;
                    }
                    double topFrac=shape.max(net.minecraft.core.Direction.Axis.Y);
                    if(topFrac<=0.05||topFrac>1.0)continue;
                    if(topFrac>=0.98){
                        bpAbove.set(wx,wy+1,wz);
                        BlockState ab=mc.level.getBlockState(bpAbove);
                        if(ab!=null&&!ab.isAir()){
                            net.minecraft.world.phys.shapes.VoxelShape abShape=ab.getCollisionShape(mc.level,bpAbove);
                            if(!abShape.isEmpty()
                                &&abShape.min(net.minecraft.core.Direction.Axis.Y)<=0.02
                                &&abShape.min(net.minecraft.core.Direction.Axis.X)<=0.125
                                &&abShape.max(net.minecraft.core.Direction.Axis.X)>=0.875
                                &&abShape.min(net.minecraft.core.Direction.Axis.Z)<=0.125
                                &&abShape.max(net.minecraft.core.Direction.Axis.Z)>=0.875){
                                continue;
                            }
                        }
                    }
                    grid[row+gx]=(float)(wy+topFrac);
                    break;
                }
            }
        }
        return grid;
    }
    private static void fireKillEffectFromTrack(Minecraft mc,ClientRuntime runtime,Settings.KillEffects cfg,KillVictimTrack tr,long now){
        Long prev=killTriggeredDedup.get(tr.entityId);
        if(prev!=null&&(now-prev.longValue())<3_500_000_000L)return;
        killTriggeredDedup.put(tr.entityId,now);
        boolean isDrone="drone".equals(cfg.mode)||cfg.mode==null;
        boolean isAbyss="abyss".equals(cfg.mode);
        boolean isPyre="pyre".equals(cfg.mode);
        if(cfg.hideCorpse||isDrone||isAbyss||isPyre){
            long hideDur=isDrone?Math.max(4_000_000_000L,(long)(3_200_000_000L/Math.max(0.45f,cfg.speed))):3_500_000_000L;
            hiddenCorpses.add(new HiddenCorpseEntry(tr.entityId,tr.x,tr.y,tr.z,now+hideDur));
        }
        int[] accents=new int[2];
        resolveThemeAccents(runtime.settings(),accents);
        float delta=1f;
        @@CAMERA_POS_SETUP@@
        float bbH=tr.bbH>0.1f?tr.bbH:1.8f;
        int groundRgb=sampleGroundBlockRgb(mc,tr.x,tr.groundY,tr.z);
        int[] gridOrigin=new int[2];
        float[] surfaceGrid=sampleTerrainSurfaceGrid(mc,tr.x,tr.groundY,tr.z,gridOrigin);
        CustomModelBridge.triggerKillEffect(
            tr.x,tr.y,tr.z,tr.groundY,bbH,groundRgb,
            camPos.x,camPos.y,camPos.z,mc.player.getYRot(),
            cfg,accents[0],accents[1],gridOrigin[0],gridOrigin[1],surfaceGrid);
        if(isDrone){
            if(pendingDroneBlasts.size()>=8)pendingDroneBlasts.remove(0);
            pendingDroneBlasts.add(new PendingDroneBlast(tr.x,tr.groundY,tr.z,cfg.scale,cfg.speed,now));
            if(tr.entityRef!=null){
                if(abyssVictims.size()>=8)abyssVictims.remove(0);
                abyssVictims.add(new AbyssVictimEntry(tr.entityRef,tr.x,tr.groundY,tr.z,bbH,tr.yaw,cfg.scale,cfg.speed,now,AbyssVictimEntry.MODE_DRONE));
            }
        }else if((isAbyss||isPyre)&&tr.entityRef!=null){
            if(abyssVictims.size()>=8)abyssVictims.remove(0);
            int mk=isPyre?AbyssVictimEntry.MODE_PYRE:AbyssVictimEntry.MODE_ABYSS;
            abyssVictims.add(new AbyssVictimEntry(tr.entityRef,tr.x,tr.groundY,tr.z,bbH,tr.yaw,cfg.scale,cfg.speed,now,mk));
        }
        playKillSound3D(mc,cfg,tr.x,tr.y+bbH*0.5,tr.z);
    }
    public static void previewKillEffect(){
        Minecraft mc=Minecraft.getInstance();
        ClientRuntime runtime=ClientRuntime.get();
        if(mc==null||mc.player==null||mc.level==null||runtime==null)return;
        Settings.KillEffects cfg=runtime.settings().killEffects;
        if(FeaturePolicy.isBlocked("killEffects")||cfg==null)return;
        double yawRad=Math.toRadians(mc.player.getYRot());
        double fx=-Math.sin(yawRad);
        double fz=Math.cos(yawRad);
        double px=mc.player.getX()+fx*4.2;
        double pz=mc.player.getZ()+fz*4.2;
        double py=sampleSolidGroundY(mc,px,mc.player.getY(),pz);
        int[] accents=new int[2];
        resolveThemeAccents(runtime.settings(),accents);
        float delta=1f;
        @@CAMERA_POS_SETUP@@
        int groundRgb=sampleGroundBlockRgb(mc,px,py,pz);
        int[] gridOrigin=new int[2];
        float[] surfaceGrid=sampleTerrainSurfaceGrid(mc,px,py,pz,gridOrigin);
        long now=System.nanoTime();
        CustomModelBridge.triggerKillEffect(
            px,py,pz,py,1.8f,groundRgb,
            camPos.x,camPos.y,camPos.z,mc.player.getYRot(),
            cfg,accents[0],accents[1],gridOrigin[0],gridOrigin[1],surfaceGrid);
        boolean isDrone="drone".equals(cfg.mode)||cfg.mode==null;
        if(isDrone){
            if(pendingDroneBlasts.size()>=8)pendingDroneBlasts.remove(0);
            pendingDroneBlasts.add(new PendingDroneBlast(px,py,pz,cfg.scale,cfg.speed,now));
            if(abyssVictims.size()>=8)abyssVictims.remove(0);
            abyssVictims.add(new AbyssVictimEntry(mc.player,px,py,pz,1.8f,mc.player.getYRot()+180f,cfg.scale,cfg.speed,now,AbyssVictimEntry.MODE_DRONE));
        }else if("abyss".equals(cfg.mode)||"pyre".equals(cfg.mode)){
            if(abyssVictims.size()>=8)abyssVictims.remove(0);
            int mk="pyre".equals(cfg.mode)?AbyssVictimEntry.MODE_PYRE:AbyssVictimEntry.MODE_ABYSS;
            abyssVictims.add(new AbyssVictimEntry(mc.player,px,py,pz,1.8f,mc.player.getYRot()+180f,cfg.scale,cfg.speed,now,mk));
        }
        playKillSound3D(mc,cfg,px,py+0.9,pz);
    }
    public static boolean shouldHideKilledCorpse(int entityId){
        if(renderingAbyssVictim||hiddenCorpses.isEmpty())return false;
        long now=System.nanoTime();
        for(int i=hiddenCorpses.size()-1;i>=0;i--){
            HiddenCorpseEntry e=hiddenCorpses.get(i);
            if(e==null||e.expiresNanos<=now)continue;
            if(e.entityId==entityId)return true;
        }
        return false;
    }
    public static boolean shouldHideKilledCorpseAt(double x,double y,double z){
        if(renderingAbyssVictim||hiddenCorpses.isEmpty())return false;
        long now=System.nanoTime();
        for(int i=hiddenCorpses.size()-1;i>=0;i--){
            HiddenCorpseEntry e=hiddenCorpses.get(i);
            if(e==null||e.expiresNanos<=now)continue;
            double dx=e.x-x,dy=e.y-y,dz=e.z-z;
            if(dx*dx+dy*dy+dz*dz<=9.0)return true;
        }
        return false;
    }
    private static boolean isHwPreviewTarget(Minecraft mc,Player other){
        if(other==null||other==mc.player||!other.isAlive()||other.isSpectator())return false;
        if(!other.isInvisible())return true;
        for(EquipmentSlot slot:ARMOR){
            if(!other.getItemBySlot(slot).isEmpty())return true;
        }
        return false;
    }

    private static boolean hasHwPreviewTarget(Minecraft mc,AABB area,float delta){
        for(Player other:mc.level.players()){
            if(isHwPreviewTarget(mc,other)&&area.contains(other.getPosition(delta)))return true;
        }
        return false;
    }

    private static boolean hasHwPreviewTarget(Minecraft mc,Vec3 center,double radius,float delta){
        double radiusSquared=radius*radius;
        for(Player other:mc.level.players()){
            if(isHwPreviewTarget(mc,other)&&other.getPosition(delta).distanceToSqr(center)<=radiusSquared)return true;
        }
        return false;
    }

    private static HwConsumableKind hwZonePreviewKind(ItemStack stack){
        if(!stack.is(Items.NETHER_STAR)&&!stack.is(Items.PRISMARINE_SHARD)&&!stack.is(Items.POPPED_CHORUS_FRUIT))return null;
        return HwPvpAndEventsLogic.classifyHwZonePreview(itemId(stack),stack.getHoverName().getString());
    }

    private static boolean isHwSnowball(ItemStack stack){
        if(!stack.is(Items.SNOWBALL))return false;
        return HwPvpAndEventsLogic.isHwSnowballPreview(stack.getHoverName().getString(),readLore(stack),extractKringeType(stack));
    }
    private static String extractKringeType(ItemStack st){
        if(st==null||st.isEmpty())return "";
        String kringeType="";
        net.minecraft.nbt.CompoundTag root=extractStackNbt(st);
        if(root!=null&&root.contains("kringeItems")){
            kringeType=nbtString(nbtCompound(root,"kringeItems"),"type");
        }
        if(kringeType.isEmpty()){
            net.minecraft.nbt.CompoundTag pbv=extractBukkitValues(st);
            if(pbv!=null){
                if(pbv.contains("kringeItems")){
                    kringeType=nbtString(nbtCompound(pbv,"kringeItems"),"type");
                }
                if(kringeType.isEmpty()){
                    String t=readBukkitKey(pbv,"kringeitems:type");
                    if(!t.isEmpty())kringeType=t;
                }
                if(kringeType.isEmpty()){
                    String t=readBukkitKey(pbv,"custom_item");
                    if(!t.isEmpty())kringeType=t;
                }
            }
        }
        return kringeType;
    }
    private static boolean isHoldingJakeLuminaire(Player player){
        if(player==null)return false;
        ItemStack[] hands=new ItemStack[]{player.getMainHandItem(),player.getOffhandItem()};
        for(ItemStack st:hands){
            if(st==null||st.isEmpty()||st.getItem()!=net.minecraft.world.item.Items.JACK_O_LANTERN)continue;
            if(HwPvpAndEventsLogic.isJakeLuminaire(itemId(st),extractKringeType(st),st.getHoverName().getString()))return true;
        }
        return false;
    }
    private static void drawHwEspBox(dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,AABB box,int rgb,float fillOpacity,float lineWidth){
        int cRgb=rgb&0xffffff;
        int strokeCol=(0xe4<<24)|cRgb;
        int fillA=Math.max(0,Math.min(200,Math.round(fillOpacity*255f)));
        int fillCol=fillA>0?((fillA<<24)|cRgb):0;
        drawBox(out,view,box,true,strokeCol,fillCol,lineWidth);
    }
    private static void drawHwSnowballTrajectory(Minecraft mc,dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,Settings.HwEsp esp,float delta){
        Player player=mc.player;
        Vec3 position=player.getEyePosition(delta).add(0,-0.1,0);
        Vec3 movement=player.getDeltaMovement();
        Vec3 velocity=player.getViewVector(delta).scale(1.5).add(movement.x,player.@@GROUND_METHOD@@()?0.0:movement.y,movement.z);
        int color=0xe4000000|(esp.idleColor&0xffffff);
        for(int step=0;step<80;step++){
            Vec3 next=position.add(velocity);
            BlockPos nextBlock=BlockPos.containing(next);
            if(!mc.level.hasChunkAt(nextBlock))break;
            BlockHitResult blockHit=mc.level.clip(new ClipContext(position,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
            boolean hitBlock=blockHit.getType()!=HitResult.Type.MISS;
            Vec3 end=hitBlock?blockHit.getLocation():next;
            EntityHitResult entityHit=ProjectileUtil.getEntityHitResult(player,position,end,new AABB(position,end).inflate(1.0),
                target->!target.isSpectator()&&target.canBeHitByProjectile(),position.distanceToSqr(end));
            if(entityHit!=null)end=entityHit.getLocation();
            dev.nightclient.renderer.WorldRibbon.line(out,view,position.x,position.y,position.z,end.x,end.y,end.z,esp.lineWidth,color);
            if(hitBlock||entityHit!=null){
                boolean hitEnemy=entityHit!=null&&entityHit.getEntity() instanceof Player&&isHwPreviewTarget(mc,(Player)entityHit.getEntity());
                AABB marker=new AABB(end.x-0.12,end.y-0.12,end.z-0.12,end.x+0.12,end.y+0.12,end.z+0.12);
                drawHwEspBox(out,view,marker,hitEnemy?esp.enemyColor:esp.idleColor,0,esp.lineWidth);
                break;
            }
            double drag=mc.level.getFluidState(BlockPos.containing(position)).getType().isSame(Fluids.WATER)?0.8:0.99;
            position=next;
            velocity=velocity.scale(drag).add(0,-0.03,0);
        }
    }

    private static int drillLevelInNbt(CompoundTag root){
        if(root==null)return 0;
        int level=0;
        for(String key:nbtKeys(root)){
            if(key.equals("Enchantments")||key.equals("custom-enchantments")||key.endsWith(":custom-enchantments")){
                for(Tag tag:nbtCompoundList(root,key)){
                    if(!(tag instanceof CompoundTag))continue;
                    CompoundTag enchant=(CompoundTag)tag;
                    level=Math.max(level,HwPvpAndEventsLogic.drillEnchantLevel(nbtString(enchant,"id"),nbtInt(enchant,"lvl")));
                    level=Math.max(level,HwPvpAndEventsLogic.drillEnchantLevel(nbtString(enchant,"minecraft:type"),nbtInt(enchant,"minecraft:level")));
                }
            }else{
                level=Math.max(level,HwPvpAndEventsLogic.drillEnchantLevel(key,nbtInt(root,key)));
            }
        }
        return level;
    }

    private static int hwDrillLevel(ItemStack tool,String toolId){
        CompoundTag root=extractStackNbt(tool);
        CompoundTag bukkit=extractBukkitValues(root);
        int level=Math.max(drillLevelInNbt(bukkit),drillLevelInNbt(root));
        if(level>0)return level;
        String customEnchantments=readBukkitKey(bukkit,"custom-enchantments");
        if(customEnchantments.isEmpty())customEnchantments=readBukkitKey(root,"custom-enchantments");
        String drill=readBukkitKey(bukkit,"drill-enchant-custom");
        if(drill.isEmpty())drill=readBukkitKey(root,"drill-enchant-custom");
        return HwPvpAndEventsLogic.detectDrillLevel(toolId,customEnchantments,drill,readLore(tool));
    }
    private static void emitHwHelperEsp(Minecraft mc,ClientRuntime runtime,dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view,float delta){
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(FeaturePolicy.isBlocked("hwhelper.zones")||hw==null||!hw.enabled||hw.esp==null||!hw.esp.enabled||@@FOOD_HUD_HIDDEN@@)return;
        Settings.HwEsp esp=hw.esp;
        Player player=mc.player;
        Vec3 pos=player.getPosition(delta);
        BlockPos block=player.blockPosition();
        int bx=block.getX(),by=block.getY(),bz=block.getZ();
        ItemStack main=player.getMainHandItem();
        ItemStack off=player.getOffhandItem();
        HwConsumableKind mainKind=hwZonePreviewKind(main);
        HwConsumableKind offKind=hwZonePreviewKind(off);

        if(esp.stun&&(mainKind==HwConsumableKind.STUN||offKind==HwConsumableKind.STUN)){
            AABB stunBox=new AABB(pos.x-15.0,pos.y-15.0,pos.z-15.0,pos.x+15.0,pos.y+15.0,pos.z+15.0);
            int rgb=hasHwPreviewTarget(mc,stunBox,delta)?esp.enemyColor:esp.idleColor;
            drawHwEspBox(out,view,stunBox,rgb,esp.fillOpacity,esp.lineWidth);
        }

        if(esp.explosiveTrap&&(mainKind==HwConsumableKind.EXPLOSIVE_TRAP||offKind==HwConsumableKind.EXPLOSIVE_TRAP)){
            double[] occupied=HwPvpAndEventsLogic.computeExplosiveTrapCheckBox(bx,by,bz);
            double[] blocks=HwPvpAndEventsLogic.computeExplosiveTrapPreviewBox(bx,by,bz);
            AABB checkArea=new AABB(occupied[0],occupied[1],occupied[2],occupied[3],occupied[4],occupied[5]);
            AABB drawArea=new AABB(blocks[0],blocks[1],blocks[2],blocks[3],blocks[4],blocks[5]);
            int rgb=hasHwPreviewTarget(mc,checkArea,delta)?esp.enemyColor:esp.idleColor;
            drawHwEspBox(out,view,drawArea,rgb,esp.fillOpacity,esp.lineWidth);
        }

        if(esp.trap&&(mainKind==HwConsumableKind.TRAP||offKind==HwConsumableKind.TRAP)){
            double[] tb=HwPvpAndEventsLogic.computeNormalTrapBox(bx,by,bz);
            AABB trapCheck=new AABB(bx-2.0,by,bz-2.0,bx+3.0,by+4.0,bz+3.0);
            AABB trapDraw=new AABB(tb[0],tb[1],tb[2],tb[3],tb[4],tb[5]);
            int rgb=hasHwPreviewTarget(mc,trapCheck,delta)?esp.enemyColor:esp.idleColor;
            drawHwEspBox(out,view,trapDraw,rgb,esp.fillOpacity,esp.lineWidth);
        }

        if(esp.snowball&&(isHwSnowball(main)||isHwSnowball(off))){
            drawHwSnowballTrajectory(mc,out,view,esp,delta);
        }

        if(esp.jakeLuminaire&&isHoldingJakeLuminaire(player)){
            int rgb=(hasHwPreviewTarget(mc,pos,15.0,delta)?esp.enemyColor:esp.idleColor)&0xffffff;
            int segs=Math.max(48,dev.nightclient.renderer.WorldRibbon.groundRingSegments(view,pos.x,pos.y+0.06,pos.z,15.0));
            if(esp.fillOpacity>0.005f){
                int wallA=Math.max(6,Math.min(180,Math.round(esp.fillOpacity*0.85f*255f)));
                drawEspCylinderWall(out,pos.x,pos.y,pos.y+2.2,pos.z,15.0,(wallA<<24)|rgb,segs);
            }
            drawEspCircleLine(out,view,pos.x,pos.y+0.04,pos.z,15.0,esp.lineWidth,(0xe4<<24)|rgb,segs);
            drawEspCircleLine(out,view,pos.x,pos.y+2.2,pos.z,15.0,Math.max(0.9f,esp.lineWidth*0.7f),(0x99<<24)|rgb,segs);
        }

        if(esp.drillHelper&&mc.hitResult instanceof BlockHitResult&&mc.hitResult.getType()==HitResult.Type.BLOCK){
            String toolId=itemId(main);
            int depth=HwPvpAndEventsLogic.isDrillTool(toolId)?hwDrillLevel(main,toolId):0;
            if(depth>0){
                BlockHitResult hit=(BlockHitResult)mc.hitResult;
                BlockPos target=hit.getBlockPos();
                net.minecraft.core.Direction side=hit.getDirection();
                double[] box=HwPvpAndEventsLogic.computeDrillBox(target.getX(),target.getY(),target.getZ(),
                    side.getStepX(),side.getStepY(),side.getStepZ(),depth);
                AABB drawArea=new AABB(box[0],box[1],box[2],box[3],box[4],box[5]).inflate(0.004);
                drawHwEspBox(out,view,drawArea,esp.drillColor,esp.fillOpacity,esp.lineWidth);
            }
        }
    }
    private static void emitBlockOverlay(Minecraft mc,ClientRuntime runtime,dev.nightclient.renderer.WorldRibbon.Quads out,dev.nightclient.renderer.WorldRibbon.View view){
        Settings.BlockOverlay cfg=runtime.settings().blockOverlay;
        if(FeaturePolicy.isBlocked("blockOverlay")||cfg==null||!cfg.enabled||@@FOOD_HUD_HIDDEN@@){blockLerpValid=false;return;}
        if(!(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult)){blockLerpValid=false;return;}
        net.minecraft.world.phys.BlockHitResult bhr=(net.minecraft.world.phys.BlockHitResult)mc.hitResult;
        if(bhr.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK){blockLerpValid=false;return;}
        net.minecraft.core.BlockPos pos=bhr.getBlockPos();
        net.minecraft.world.level.block.state.BlockState state=mc.level.getBlockState(pos);
        if(state.isAir()||!mc.level.getWorldBorder().isWithinBounds(pos)){blockLerpValid=false;return;}
        net.minecraft.world.phys.shapes.VoxelShape shape=state.getShape(mc.level,pos,net.minecraft.world.phys.shapes.CollisionContext.of(mc.player));
        if(shape.isEmpty()){blockLerpValid=false;return;}
        List<AABB> boxes=cfg.exactShape?shape.toAabbs():Collections.singletonList(shape.bounds());
        if(boxes.isEmpty()){blockLerpValid=false;return;}
        AABB union=shape.bounds().move(pos.getX(),pos.getY(),pos.getZ());
        long now=System.nanoTime();
        float dt=blockLerpLastNanos==0L?0.016f:(float)Math.max(0.0,Math.min(0.1,(now-blockLerpLastNanos)*1e-9));
        blockLerpLastNanos=now;
        double shiftX=0,shiftY=0,shiftZ=0;
        if(cfg.smooth){
            if(!blockLerpValid){
                blockLerpMinX=union.minX;blockLerpMinY=union.minY;blockLerpMinZ=union.minZ;
                blockLerpMaxX=union.maxX;blockLerpMaxY=union.maxY;blockLerpMaxZ=union.maxZ;
                blockLerpValid=true;
            }else{
                double t=1.0-Math.exp(-dt*cfg.smoothSpeed);
                blockLerpMinX+=(union.minX-blockLerpMinX)*t;
                blockLerpMinY+=(union.minY-blockLerpMinY)*t;
                blockLerpMinZ+=(union.minZ-blockLerpMinZ)*t;
                blockLerpMaxX+=(union.maxX-blockLerpMaxX)*t;
                blockLerpMaxY+=(union.maxY-blockLerpMaxY)*t;
                blockLerpMaxZ+=(union.maxZ-blockLerpMaxZ)*t;
            }
            shiftX=((blockLerpMinX+blockLerpMaxX)-(union.minX+union.maxX))*0.5;
            shiftY=((blockLerpMinY+blockLerpMaxY)-(union.minY+union.maxY))*0.5;
            shiftZ=((blockLerpMinZ+blockLerpMaxZ)-(union.minZ+union.maxZ))*0.5;
        }else{
            blockLerpValid=false;
        }
        int baseRgb=(cfg.useThemeAccent&&runtime.settings().theme!=null?runtime.settings().theme.accent:cfg.color)&0x00ffffff;
        float pulseMult=cfg.pulse?(0.82f+0.18f*(float)Math.sin(ClientRuntime.nowSeconds()*3.6)):1.0f;
        int strokeAlpha=Math.max(0,Math.min(255,Math.round(cfg.outlineOpacity*pulseMult*255f)));
        int fillAlpha=Math.max(0,Math.min(255,Math.round(cfg.fillOpacity*pulseMult*255f)));
        int strokeColor=(strokeAlpha<<24)|baseRgb;
        int fillColor=(fillAlpha<<24)|baseRgb;
        String mode=cfg.mode==null?"both":cfg.mode;
        boolean doStroke=!"fill".equals(mode);
        boolean doFill=!"outline".equals(mode);
        boolean corners="corners".equals(mode);
        if(cfg.smooth&&boxes.size()==1){
            AABB b=new AABB(blockLerpMinX,blockLerpMinY,blockLerpMinZ,blockLerpMaxX,blockLerpMaxY,blockLerpMaxZ).inflate(0.0025);
            if(corners)drawCornerBox(out,view,b,strokeColor,doFill?fillColor:0,cfg.lineWidth);
            else drawBox(out,view,b,doStroke,strokeColor,doFill?fillColor:0,cfg.lineWidth);
        }else{
            for(int i=0;i<boxes.size();i++){
                AABB b=boxes.get(i).move(pos.getX()+shiftX,pos.getY()+shiftY,pos.getZ()+shiftZ).inflate(0.0025);
                if(corners)drawCornerBox(out,view,b,strokeColor,doFill?fillColor:0,cfg.lineWidth);
                else drawBox(out,view,b,doStroke,strokeColor,doFill?fillColor:0,cfg.lineWidth);
            }
        }
    }
    public static void onBeforeDestroyBlock(net.minecraft.core.BlockPos pos){
        if(pos==null)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.level==null)return;
        net.minecraft.world.level.block.state.BlockState st=mc.level.getBlockState(pos);
        if(st==null||st.isAir())return;
        @@COSMETICS_IDENTIFIER@@ key=@@BLOCK_REGISTRY@@.getKey(st.getBlock());
        if(key!=null)recentBrokenBlocks.put(Long.valueOf(pos.asLong()),new BrokenBlockEntry(key.getPath(),System.nanoTime()+1_500_000_000L));
    }
    public static String crosshairBlockId(){
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.level==null||!(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult))return "";
        net.minecraft.world.phys.BlockHitResult bhr=(net.minecraft.world.phys.BlockHitResult)mc.hitResult;
        if(bhr.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK)return "";
        net.minecraft.world.level.block.state.BlockState st=mc.level.getBlockState(bhr.getBlockPos());
        if(st==null||st.isAir())return "";
        @@COSMETICS_IDENTIFIER@@ key=@@BLOCK_REGISTRY@@.getKey(st.getBlock());
        return key==null?"":key.getPath();
    }
    public static void playClientSound(String soundId,float volume,float pitch){
        if(soundId==null||soundId.isEmpty()||volume<=0.001f)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||mc.getSoundManager()==null)return;
        try{
            @@COSMETICS_IDENTIFIER@@ id=GameBridge.identifier(soundId);
            net.minecraft.sounds.SoundEvent ev=net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id);
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(ev,pitch,volume));
        }catch(Throwable ignored){}
    }
    public static net.minecraft.client.resources.sounds.SoundInstance replacePlayedSound(net.minecraft.client.resources.sounds.SoundInstance sound){
        if(sound==null)return null;
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("soundControl")||runtime==null||runtime.settings().soundControl==null||!runtime.settings().soundControl.enabled)return sound;
        try{
            Object loc=@@SOUND_INSTANCE_ID@@;
            if(loc==null)return sound;
            String soundId=loc.toString();
            SoundControlLogic.Mp3Playback mp3=SoundControlLogic.resolveCustomTntMp3(runtime.settings().soundControl,soundId);
            if(mp3!=null){
                float atten=1.0f;
                Minecraft mc=Minecraft.getInstance();
                if(mc!=null){
                    if(mc.options!=null){
                        try{
                            atten*=mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER);
                            atten*=mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.BLOCKS);
                        }catch(Throwable ignored){}
                    }
                    if(mc.player!=null&&sound.getAttenuation()!=net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE){
                        double dx=sound.getX()-mc.player.getX(),dy=sound.getY()-mc.player.getY(),dz=sound.getZ()-mc.player.getZ();
                        double dist=Math.sqrt(dx*dx+dy*dy+dz*dz);
                        double maxRange=mp3.explosion?64.0:20.0;
                        float distScale=(float)Math.max(0.0,1.0-(dist/maxRange));
                        atten*=distScale;
                    }
                }
                float effVol=mp3.volume*atten;
                boolean played=true;
                if(effVol>0.005f){
                    played=runtime.playCustomAudio(mp3.filePath,effVol,mp3.pitch);
                }
                if(customTntSoundTags.size()>64)customTntSoundTags.clear();
                customTntSoundTags.put(sound,Integer.valueOf(played?1:4));
                return sound;
            }
            SoundControlLogic.SoundReplacement rep=SoundControlLogic.resolveCustomTntReplacement(runtime.settings().soundControl,soundId);
            if(rep==null)return sound;
            String normId=soundId.toLowerCase(Locale.ROOT);
            int colonIdx=normId.indexOf(':');
            if(colonIdx>=0)normId=normId.substring(colonIdx+1);
            boolean isExplosion=normId.startsWith("entity.generic.explode")||normId.startsWith("entity.dragon_fireball.explode");
            @@COSMETICS_IDENTIFIER@@ targetId=GameBridge.identifier(rep.soundId);
            net.minecraft.sounds.SoundEvent ev=net.minecraft.sounds.SoundEvent.createVariableRangeEvent(targetId);
            net.minecraft.client.resources.sounds.SoundInstance replaced=new net.minecraft.client.resources.sounds.SimpleSoundInstance(
                ev,sound.getSource(),rep.volume,rep.pitch,
                net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom(),
                sound.getX(),sound.getY(),sound.getZ());
            if(customTntSoundTags.size()>64)customTntSoundTags.clear();
            customTntSoundTags.put(replaced,Integer.valueOf(isExplosion?3:2));
            return replaced;
        }catch(Throwable ignored){
            return sound;
        }
    }
    public static float scalePlayedSoundVolume(net.minecraft.client.resources.sounds.SoundInstance sound,float origVolume){
        if(sound==null||origVolume<=0.0f)return origVolume;
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null)return origVolume;
        Settings.SoundControl cfg=runtime.settings().soundControl;
        if(FeaturePolicy.isBlocked("soundControl")||cfg==null||!cfg.enabled)return origVolume;
        try{
            Integer tag=customTntSoundTags.get(sound);
            if(tag!=null){
                int t=tag.intValue();
                if(t==1)return 0.0f;
                if(t==2)return origVolume;
                if(t==3)return Math.max(0.0f,Math.min(2.0f,origVolume*cfg.explosionVolume));
            }
            Object loc=@@SOUND_INSTANCE_ID@@;
            if(loc==null)return origVolume;
            String soundId=loc.toString();
            String normPath=soundId.toLowerCase(Locale.ROOT);
            int ci=normPath.indexOf(':');
            if(ci>=0)normPath=normPath.substring(ci+1);
            String blockPath="";
            if((normPath.startsWith("block.")||normPath.startsWith("liquid."))&&cfg.muteBlocks&&cfg.mutedBlocks!=null&&!cfg.mutedBlocks.isEmpty()&&sound.getAttenuation()!=net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE){
                Minecraft mc=Minecraft.getInstance();
                if(mc!=null&&mc.level!=null){
                    int bx=(int)Math.floor(sound.getX()),by=(int)Math.floor(sound.getY()),bz=(int)Math.floor(sound.getZ());
                    net.minecraft.core.BlockPos bp=new net.minecraft.core.BlockPos(bx,by,bz);
                    Long bpKey=Long.valueOf(bp.asLong());
                    boolean isBreakSound=normPath.endsWith(".break")||normPath.endsWith(".shatter");
                    if(isBreakSound){
                        BrokenBlockEntry broken=recentBrokenBlocks.get(bpKey);
                        long nowNanos=System.nanoTime();
                        if(broken!=null&&broken.expiresNanos>=nowNanos&&broken.path!=null&&!broken.path.isEmpty()){
                            blockPath=broken.path;
                        }else if(broken!=null){
                            recentBrokenBlocks.remove(bpKey);
                        }
                    }else if(normPath.endsWith(".place")){
                        recentBrokenBlocks.remove(bpKey);
                    }
                    if(blockPath.isEmpty()){
                        net.minecraft.world.level.block.state.BlockState st=mc.level.getBlockState(bp);
                        if(st==null||st.isAir()){
                            st=mc.level.getBlockState(new net.minecraft.core.BlockPos(bx,(int)Math.floor(sound.getY()-0.35),bz));
                        }
                        if(st!=null&&!st.isAir()){
                            @@COSMETICS_IDENTIFIER@@ bk=@@BLOCK_REGISTRY@@.getKey(st.getBlock());
                            if(bk!=null)blockPath=bk.getPath();
                        }
                    }
                }
            }
            boolean allowMp3Mute=tag==null||tag.intValue()!=4;
            float mult=SoundControlLogic.computeVolumeMultiplier(cfg,soundId,blockPath,allowMp3Mute);
            if(mult<=0.0005f)return 0.0f;
            if(Math.abs(mult-1.0f)<0.001f)return origVolume;
            return Math.max(0.0f,Math.min(2.0f,origVolume*mult));
        }catch(Throwable ignored){
            return origVolume;
        }
    }
    private static void tickTntCountdownSounds(Minecraft mc,ClientRuntime runtime){
        Settings.SoundControl cfg=runtime.settings().soundControl;
        if(FeaturePolicy.isBlocked("soundControl")||cfg==null||!cfg.enabled||!cfg.customTnt||!cfg.tntCountdownTicks||mc.level==null||mc.player==null)return;
        for(Entity e:mc.level.entitiesForRendering()){
            if(!(e instanceof net.minecraft.world.entity.item.PrimedTnt)||!e.isAlive())continue;
            if(distanceSquared(e,mc.player)>400.0)continue;
            net.minecraft.world.entity.item.PrimedTnt tnt=(net.minecraft.world.entity.item.PrimedTnt)e;
            int fuse=FeatureBridge.tntRemainingTicks(tnt);
            if(!SoundControlLogic.isTntCountdownTick(fuse))continue;
            Integer prev=tntLastCountdownTick.get(Integer.valueOf(tnt.getId()));
            if(prev!=null&&prev.intValue()==fuse)continue;
            if(tntLastCountdownTick.size()>64)tntLastCountdownTick.clear();
            tntLastCountdownTick.put(Integer.valueOf(tnt.getId()),Integer.valueOf(fuse));
            playClientSound("minecraft:block.note_block.hat",Math.min(1.5f,cfg.tntVolume*0.65f),SoundControlLogic.tntCountdownPitch(fuse));
        }
    }
    public static boolean shouldSuppressUnfocusedPause(){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("tapeMouse")||runtime==null||runtime.settings().tapeMouse==null)return false;
        Settings.TapeMouse tm=runtime.settings().tapeMouse;
        return tm.enabled&&tm.workInBackground;
    }
    public static boolean shouldKeepTapeAttackActive(){
        ClientRuntime runtime=ClientRuntime.get();
        if(FeaturePolicy.isBlocked("tapeMouse")||runtime==null||runtime.settings().tapeMouse==null)return false;
        Settings.TapeMouse tm=runtime.settings().tapeMouse;
        Minecraft mc=Minecraft.getInstance();
        boolean holdingAttack="attack".equals(tm.action)||(mc!=null&&mc.options!=null&&tapeHeldMapping==mc.options.keyAttack);
        return tm.enabled&&tm.workInBackground&&tm.delayTicks<=0&&holdingAttack&&runtime.tapeMouseLogic().isHolding();
    }
    private static void setTapeKeyDown(net.minecraft.client.KeyMapping km,boolean down){
        if(km==null)return;
        if(down){
            if(km instanceof net.minecraft.client.ToggleKeyMapping){
                if(!km.isDown())km.setDown(true);
            }else{
                km.setDown(true);
            }
        }else{
            km.setDown(false);
            if(km instanceof net.minecraft.client.ToggleKeyMapping&&km.isDown()){
                km.setDown(true);
            }
        }
    }
    private static void holdTapeKey(Minecraft mc,net.minecraft.client.KeyMapping target){
        if(tapeHeldMapping!=null&&tapeHeldMapping!=target){
            boolean wasAttack=mc!=null&&mc.options!=null&&tapeHeldMapping==mc.options.keyAttack;
            setTapeKeyDown(tapeHeldMapping,false);
            tapeHeldMapping=null;
            if(wasAttack&&mc.gameMode!=null&&mc.gameMode.isDestroying()){
                mc.gameMode.stopDestroyBlock();
            }
        }
        if(target!=null){
            tapeHeldMapping=target;
            setTapeKeyDown(target,true);
        }
    }
    private static void pulseTapeKey(net.minecraft.client.KeyMapping km){
        if(km==null)return;
        if(tapePulseMapping!=null&&tapePulseMapping!=km){
            setTapeKeyDown(tapePulseMapping,false);
        }
        tapePulseMapping=km;
        setTapeKeyDown(km,true);
    }
    private static boolean isHoldPolledTapeKey(Minecraft mc,net.minecraft.client.KeyMapping km){
        if(mc==null||mc.options==null||km==null)return false;
        return km==mc.options.keyUp
            ||km==mc.options.keyDown
            ||km==mc.options.keyLeft
            ||km==mc.options.keyRight
            ||km==mc.options.keyJump
            ||km==mc.options.keyShift
            ||km==mc.options.keySprint
            ||km==mc.options.keyPlayerList;
    }
    private static void clickBoundTapeKey(net.minecraft.client.KeyMapping km){
        if(km==null||km.isUnbound())return;
        try{
            com.mojang.blaze3d.platform.InputConstants.Key key=com.mojang.blaze3d.platform.InputConstants.getKey(km.saveString());
            if(key!=null&&!com.mojang.blaze3d.platform.InputConstants.UNKNOWN.equals(key)){
                net.minecraft.client.KeyMapping.click(key);
            }
        }catch(Throwable ignored){}
    }
    private static void tickTapeMouse(Minecraft mc,ClientRuntime runtime){
        if(tapePulseMapping!=null){
            setTapeKeyDown(tapePulseMapping,false);
            tapePulseMapping=null;
        }
        Settings.TapeMouse cfg=runtime.settings().tapeMouse;
        boolean inWorld=mc!=null&&mc.player!=null&&mc.level!=null;
        boolean screenOpen=inWorld&&mc.gui!=null&&@@SCREEN@@!=null;
        boolean tookDamage=inWorld&&mc.player.hurtTime>lastTapeHurtTime&&mc.player.hurtTime>=8;
        lastTapeHurtTime=inWorld?mc.player.hurtTime:0;
        boolean wasEnabled=cfg!=null&&cfg.enabled;
        TapeMouseLogic.TickStep step=runtime.tapeMouseLogic().step(cfg,inWorld,screenOpen,tookDamage);
        if(wasEnabled&&cfg!=null&&!cfg.enabled&&tookDamage){
            runtime.changed();
            sendChatMessage(dev.nightclient.i18n.I18n.text(runtime.settings().language,"tapeMouse.msg.damage_stop"));
        }
        if(step.releaseHold||(!step.holdDown&&tapeHeldMapping!=null))releaseTapeMouseKeys(mc);
        if(!inWorld||cfg==null||(!step.holdDown&&!step.triggerClick))return;
        String act=cfg.action;
        if("attack".equals(act)){
            if(step.holdDown){
                holdTapeKey(mc,mc.options!=null?mc.options.keyAttack:null);
                if(screenOpen&&mc instanceof dev.nightclient.platform.mixin.MinecraftTapeAccessor){
                    ((dev.nightclient.platform.mixin.MinecraftTapeAccessor)mc).nightclient$continueAttack(true);
                }
            }else if(step.triggerClick){
                if(mc instanceof dev.nightclient.platform.mixin.MinecraftTapeAccessor){
                    dev.nightclient.platform.mixin.MinecraftTapeAccessor acc=(dev.nightclient.platform.mixin.MinecraftTapeAccessor)mc;
                    acc.nightclient$setMissTime(0);
                    acc.nightclient$startAttack();
                }
            }
        }else if("use".equals(act)){
            if(step.holdDown){
                holdTapeKey(mc,mc.options!=null?mc.options.keyUse:null);
            }else if(step.triggerClick){
                if(mc instanceof dev.nightclient.platform.mixin.MinecraftTapeAccessor){
                    dev.nightclient.platform.mixin.MinecraftTapeAccessor acc=(dev.nightclient.platform.mixin.MinecraftTapeAccessor)mc;
                    acc.nightclient$setRightClickDelay(0);
                    acc.nightclient$startUseItem();
                }
            }
        }else{
            net.minecraft.client.KeyMapping km=resolveTapeKeyMapping(mc,cfg);
            if(step.holdDown){
                holdTapeKey(mc,km);
                if(screenOpen&&mc.options!=null&&km==mc.options.keyAttack&&mc instanceof dev.nightclient.platform.mixin.MinecraftTapeAccessor){
                    ((dev.nightclient.platform.mixin.MinecraftTapeAccessor)mc).nightclient$continueAttack(true);
                }
            }else if(step.triggerClick&&km!=null){
                if(mc.options!=null&&km==mc.options.keyAttack&&mc instanceof dev.nightclient.platform.mixin.MinecraftTapeAccessor){
                    dev.nightclient.platform.mixin.MinecraftTapeAccessor acc=(dev.nightclient.platform.mixin.MinecraftTapeAccessor)mc;
                    acc.nightclient$setMissTime(0);
                    acc.nightclient$startAttack();
                }else if(mc.options!=null&&km==mc.options.keyUse&&mc instanceof dev.nightclient.platform.mixin.MinecraftTapeAccessor){
                    dev.nightclient.platform.mixin.MinecraftTapeAccessor acc=(dev.nightclient.platform.mixin.MinecraftTapeAccessor)mc;
                    acc.nightclient$setRightClickDelay(0);
                    acc.nightclient$startUseItem();
                }else if(isHoldPolledTapeKey(mc,km)){
                    pulseTapeKey(km);
                }else if("drop".equals(act)){
                    clickBoundTapeKey(km);
                }else{
                    clickBoundTapeKey(km);
                    pulseTapeKey(km);
                }
            }
        }
    }
    private static net.minecraft.client.KeyMapping resolveTapeKeyMapping(Minecraft mc,Settings.TapeMouse cfg){
        if(mc==null||mc.options==null||cfg==null)return null;
        if("attack".equals(cfg.action))return mc.options.keyAttack;
        if("use".equals(cfg.action))return mc.options.keyUse;
        if("forward".equals(cfg.action))return mc.options.keyUp;
        if("jump".equals(cfg.action))return mc.options.keyJump;
        if("sneak".equals(cfg.action))return mc.options.keyShift;
        if("sprint".equals(cfg.action))return mc.options.keySprint;
        if("drop".equals(cfg.action))return mc.options.keyDrop;
        String custom=cfg.customKey==null?"":cfg.customKey.trim();
        if(custom.isEmpty()||custom.equalsIgnoreCase(com.mojang.blaze3d.platform.InputConstants.UNKNOWN.getName())){
            return null;
        }
        for(net.minecraft.client.KeyMapping km:mc.options.keyMappings){
            if(km==null)continue;
            if(custom.equalsIgnoreCase(km.getName()))return km;
            if(!km.isUnbound()&&custom.equalsIgnoreCase(km.saveString()))return km;
        }
        return null;
    }
    private static void releaseTapeMouseKeys(Minecraft mc){
        if(tapePulseMapping!=null){
            setTapeKeyDown(tapePulseMapping,false);
            tapePulseMapping=null;
        }
        if(tapeHeldMapping!=null){
            boolean wasAttack=mc!=null&&mc.options!=null&&tapeHeldMapping==mc.options.keyAttack;
            setTapeKeyDown(tapeHeldMapping,false);
            tapeHeldMapping=null;
            if(wasAttack&&mc.gameMode!=null&&mc.gameMode.isDestroying()){
                mc.gameMode.stopDestroyBlock();
            }
        }
    }
    private static ItemStack hwPendingStackSnapshot=ItemStack.EMPTY;
    private static boolean isStackOnCooldown(Player player,ItemStack stack){
        if(player==null||stack==null||stack.isEmpty())return false;
        try{return @@ITEM_ON_COOLDOWN@@;}catch(Throwable ignored){return false;}
    }
    private static boolean isItemOnCooldown(Minecraft mc,net.minecraft.world.item.Item item){
        if(mc==null||mc.player==null||item==null)return false;
        try{return @@ITEM_COOLDOWN_BY_ITEM@@;}catch(Throwable ignored){return false;}
    }
    private static int countInventoryItem(Minecraft mc,net.minecraft.world.item.Item item){
        if(mc==null||mc.player==null||item==null)return 0;
        int total=0;
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        for(int i=0;i<36;i++){
            ItemStack st=inv.getItem(i);
            if(!st.isEmpty()&&st.getItem()==item)total+=st.getCount();
        }
        ItemStack off=mc.player.getOffhandItem();
        if(!off.isEmpty()&&off.getItem()==item)total+=off.getCount();
        return total;
    }
    private static void pollHwTrapActionTimer(Minecraft mc,ClientRuntime runtime){
        if(mc==null||mc.player==null||runtime==null||runtime.hwhelper()==null)return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        HwPvpAndEventsLogic.TrapActionTimer actionTimer=runtime.hwhelper().trapActionTimer();
        if(FeaturePolicy.isBlocked("hwhelper.timers")||hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled||!hw.timers.actionbarTimer){
            actionTimer.reset();
            return;
        }
        long nowMs=System.currentTimeMillis();
        boolean expCd=hw.timers.explosiveTraps&&isItemOnCooldown(mc,net.minecraft.world.item.Items.PRISMARINE_SHARD);
        int expCount=countInventoryItem(mc,net.minecraft.world.item.Items.PRISMARINE_SHARD);
        boolean trapCd=hw.timers.traps&&isItemOnCooldown(mc,net.minecraft.world.item.Items.POPPED_CHORUS_FRUIT);
        int trapCount=countInventoryItem(mc,net.minecraft.world.item.Items.POPPED_CHORUS_FRUIT);
        HwPvpAndEventsLogic.HwConsumableKind triggered=actionTimer.pollInventory(expCd,expCount,trapCd,trapCount,nowMs);
        if(triggered!=null){
            runtime.hwhelper().timerTracker().onOwnConsumableUsed(
                triggered,mc.player.getX(),mc.player.getY(),mc.player.getZ(),hw.timers,nowMs);
        }
        String bar=actionTimer.nextActionbarText(nowMs,runtime.settings().language);
        if(bar!=null){
            setActionbarMessage(mc,bar);
        }
    }
    private static void handleTreasureCompassChat(Minecraft mc,ClientRuntime runtime,String rawPlain){
        if(mc==null||mc.player==null||mc.level==null||runtime==null||rawPlain==null||rawPlain.isEmpty())return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(FeaturePolicy.isBlocked("hwhelper.compassWaypoint")||FeaturePolicy.isBlocked("waypoints")||hw==null||!hw.enabled||!hw.compassWaypoint)return;
        int[] coords=HwPvpAndEventsLogic.parseTreasureCompassCoords(rawPlain);
        if(coords==null)return;
        Settings.Waypoints wps=runtime.settings().waypoints;
        if(wps==null)return;
        int wx=coords[0];
        int wy=coords[1]==Integer.MIN_VALUE?(int)Math.floor(mc.player.getY()):coords[1];
        int wz=coords[2];
        String dim=@@DIMENSION@@;
        String worldId=currentWorldId();
        String worldLabel=currentWorldLabel();
        if(wps.points!=null){
            for(Iterator<Waypoint> it=wps.points.iterator();it.hasNext();){
                Waypoint existing=it.next();
                if(existing!=null&&("Сокровище".equals(existing.label)||"Treasure".equals(existing.label))
                    &&dim.equals(existing.dimension)&&existing.matchesWorld(worldId)){
                    it.remove();
                }
            }
        }
        String lang=dev.nightclient.i18n.I18n.language(runtime.settings().language);
        String wpLabel="ru".equals(lang)?"Сокровище":"Treasure";
        Waypoint created=wps.add(wpLabel,wx+0.5,wy,wz+0.5,dim,worldId,worldLabel);
        if(created!=null){
            created.color=0xfff59e0b;
            created.icon="minecraft:compass";
            wps.enabled=true;
            runtime.changed();
            Map<String,Object> args=new LinkedHashMap<String,Object>(4);
            args.put("x",Integer.valueOf(wx));
            args.put("y",Integer.valueOf(wy));
            args.put("z",Integer.valueOf(wz));
            sendChatMessage(dev.nightclient.i18n.I18n.format(lang,"hwhelper.msg.treasure_waypoint",args));
        }
    }
    private static void pollPendingHwUse(Minecraft mc,ClientRuntime runtime){
        if(mc==null||mc.player==null||runtime==null||runtime.hwhelper()==null)return;
        HwPvpAndEventsLogic.HwTimerTracker tracker=runtime.hwhelper().timerTracker();
        if(!tracker.hasPendingUse())return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(FeaturePolicy.isBlocked("hwhelper.timers")||hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled)return;
        int slot=tracker.pendingSlot();
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        ItemStack cur=slot==40?mc.player.getOffhandItem():(slot>=0&&slot<36?inv.getItem(slot):ItemStack.EMPTY);
        String curId=cur==null||cur.isEmpty()?"":itemId(cur);
        int curCount=cur==null||cur.isEmpty()?0:cur.getCount();
        boolean cd=isStackOnCooldown(mc.player,cur)||isStackOnCooldown(mc.player,hwPendingStackSnapshot);
        tracker.pollPendingUse(curId,curCount,cd,hw.timers,System.currentTimeMillis());
        if(!tracker.hasPendingUse())hwPendingStackSnapshot=ItemStack.EMPTY;
    }
    private static void syncHwHolograms(Minecraft mc,ClientRuntime runtime){
        if(mc==null||mc.level==null||mc.player==null||runtime==null||runtime.hwhelper()==null)return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(FeaturePolicy.isBlocked("hwhelper.timers")||hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled)return;
        if(Math.abs(mc.player.tickCount-lastHwHoloScanTick)<4)return;
        lastHwHoloScanTick=mc.player.tickCount;
        long nowMs=System.currentTimeMillis();
        HwPvpAndEventsLogic.HwTimerTracker tracker=runtime.hwhelper().timerTracker();
        for(Entity e:mc.level.entitiesForRendering()){
            if(e==null||!e.isAlive()||distanceSquared(e,mc.player)>1764.0)continue;
            observeHwHologram(e,tracker,hw.timers,nowMs);
        }
        tracker.pruneMissingHolograms(nowMs);
    }
    private static void observeHwHologram(Entity e,HwPvpAndEventsLogic.HwTimerTracker tracker,Settings.HwTimers cfg,long nowMs){
        net.minecraft.network.chat.Component text;
        if(e instanceof net.minecraft.world.entity.Display.TextDisplay){
            text=((HwTextDisplayAccessor)e).nightclient$getSyncedText();
        }else if(e instanceof net.minecraft.world.entity.decoration.ArmorStand){
            text=e.getCustomName();
        }else{
            return;
        }
        tracker.onHologramText(e.getId(),text==null?null:text.getString(),e.getX(),e.getY(),e.getZ(),cfg,nowMs);
    }
    public static void onHwHologramUpdated(net.minecraft.client.multiplayer.ClientLevel level,int id){
        ClientRuntime runtime=ClientRuntime.get();
        Minecraft mc=Minecraft.getInstance();
        if(runtime==null||level==null||mc.level!=level||mc.player==null)return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(FeaturePolicy.isBlocked("hwhelper.timers")||hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled)return;
        Entity entity=level.getEntity(id);
        if(entity==null||!entity.isAlive()||distanceSquared(entity,mc.player)>1764.0)return;
        observeHwHologram(entity,runtime.hwhelper().timerTracker(),hw.timers,System.currentTimeMillis());
    }
    public static void onHwHologramsRemoved(it.unimi.dsi.fastutil.ints.IntList ids){
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null)return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(FeaturePolicy.isBlocked("hwhelper.timers")||hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled)return;
        HwPvpAndEventsLogic.HwTimerTracker tracker=runtime.hwhelper().timerTracker();
        for(int i=0;i<ids.size();i++)tracker.removeHologram(ids.getInt(i));
    }
    public static java.util.function.BiConsumer<BlockPos,BlockState> hwTrapBlockObserver(){
        ClientRuntime runtime=ClientRuntime.get();
        Minecraft mc=Minecraft.getInstance();
        if(runtime==null||mc.level==null||mc.player==null||FeaturePolicy.isBlocked("hwhelper.timers"))return null;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled
            ||(!hw.timers.traps&&!hw.timers.explosiveTraps)||!isHolyWorldServer())return null;
        HwPvpAndEventsLogic.HwTimerTracker tracker=runtime.hwhelper().timerTracker();
        long now=System.currentTimeMillis();
        double px=mc.player.getX(),py=mc.player.getY(),pz=mc.player.getZ();
        return (pos,state)->{
            double dx=pos.getX()-px,dy=pos.getY()-py,dz=pos.getZ()-pz;
            if(dx*dx+dy*dy+dz*dz>3136.0)return;
            tracker.onTrapBlock(pos.getX(),pos.getY(),pos.getZ(),
                state.is(net.minecraft.world.level.block.Blocks.OBSIDIAN),
                state.is(net.minecraft.world.level.block.Blocks.IRON_BARS),hw.timers,now);
        };
    }
    public static void clearObservedHwTimers(){
        hwPendingStackSnapshot=ItemStack.EMPTY;
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime!=null&&runtime.hwhelper()!=null){
            runtime.hwhelper().timerTracker().clear();
            runtime.hwhelper().trapActionTimer().reset();
        }
    }
    public static void onHwCastSound(net.minecraft.network.protocol.game.ClientboundSoundPacket packet){
        if(!"minecraft:block.beacon.deactivate".equals(@@HW_CAST_SOUND_ID@@.toString()))return;
        Minecraft mc=Minecraft.getInstance();
        ClientRuntime runtime=ClientRuntime.get();
        if(runtime==null||mc.level==null||mc.player==null||!isHolyWorldServer()||FeaturePolicy.isBlocked("hwhelper.timers"))return;
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled||!hw.timers.stuns)return;
        double x=packet.getX(),y=packet.getY(),z=packet.getZ();
        double dx=x-mc.player.getX(),dy=y-mc.player.getY(),dz=z-mc.player.getZ();
        if(dx*dx+dy*dy+dz*dz>3136.0)return;
        runtime.hwhelper().timerTracker().onStunCast(x,y,z,hw.timers,System.currentTimeMillis());
    }
    private static boolean isHolyWorldServer(){
        String srv=SessionBridge.currentServerLabel();
        if(srv==null||srv.isEmpty())return false;
        String lower=srv.toLowerCase(Locale.ROOT);
        return lower.contains("holyworld")||lower.contains("holy-world")||lower.contains("play.hw");
    }
    private static boolean isExplosiveThingStack(ItemStack st,boolean onHolyWorld){
        if(st==null||st.isEmpty())return false;
        net.minecraft.world.item.Item it=st.getItem();
        if(it!=net.minecraft.world.item.Items.FIRE_CHARGE
            &&it!=net.minecraft.world.item.Items.FIREWORK_STAR
            &&it!=net.minecraft.world.item.Items.TNT
            &&it!=net.minecraft.world.item.Items.GUNPOWDER){
            return false;
        }
        return HwPvpAndEventsLogic.isExplosiveThing(
            itemId(st),st.getHoverName().getString(),readLore(st),extractKringeType(st),onHolyWorld);
    }
    private static int countExplosiveThings(Minecraft mc,boolean onHolyWorld,boolean[] anyOnVanillaCdOut){
        if(mc==null||mc.player==null)return 0;
        int total=0;
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        for(int i=0;i<36;i++){
            ItemStack st=inv.getItem(i);
            if(isExplosiveThingStack(st,onHolyWorld)){
                total+=st.getCount();
                if(anyOnVanillaCdOut!=null&&!anyOnVanillaCdOut[0]&&isStackOnCooldown(mc.player,st)){
                    anyOnVanillaCdOut[0]=true;
                }
            }
        }
        ItemStack off=mc.player.getOffhandItem();
        if(isExplosiveThingStack(off,onHolyWorld)){
            total+=off.getCount();
            if(anyOnVanillaCdOut!=null&&!anyOnVanillaCdOut[0]&&isStackOnCooldown(mc.player,off)){
                anyOnVanillaCdOut[0]=true;
            }
        }
        return total;
    }
    private static void pollExplosiveThingCooldown(Minecraft mc,ClientRuntime runtime){
        if(mc==null||mc.player==null||runtime==null||runtime.hwhelper()==null)return;
        HwPvpAndEventsLogic.ExplosiveThingCooldownTracker tracker=runtime.hwhelper().explosiveThingCooldown();
        if(!tracker.hasPending())return;
        boolean onHw=isHolyWorldServer();
        boolean[] stackCd=new boolean[]{false};
        int totalCount=countExplosiveThings(mc,onHw,stackCd);
        int slot=tracker.pendingSlot();
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        ItemStack cur=slot==40?mc.player.getOffhandItem():(slot>=0&&slot<36?inv.getItem(slot):ItemStack.EMPTY);
        String curId=cur==null||cur.isEmpty()?"":itemId(cur);
        int curCount=cur==null||cur.isEmpty()?0:cur.getCount();
        boolean vanillaCd=stackCd[0]||isItemOnCooldown(mc,net.minecraft.world.item.Items.FIRE_CHARGE)||isStackOnCooldown(mc.player,cur);
        tracker.pollInventory(curId,curCount,totalCount,vanillaCd,System.currentTimeMillis());
    }
    private static void registerPendingHwUse(Minecraft mc,ClientRuntime runtime,Player player,int slot,ItemStack stack,double tx,double ty,double tz){
        if(mc==null||player!=mc.player||runtime==null||runtime.hwhelper()==null||stack==null||stack.isEmpty())return;
        GameBridge.rememberCooldownItem(stack);
        String id=itemId(stack);
        String name=stack.getHoverName().getString();
        String lore=readLore(stack);
        boolean onCd=isStackOnCooldown(player,stack);
        boolean onHw=isHolyWorldServer();
        String nbtType=extractKringeType(stack);
        if(HwPvpAndEventsLogic.isExplosiveThing(id,name,lore,nbtType,onHw)){
            boolean[] stackCd=new boolean[]{false};
            int totalCount=countExplosiveThings(mc,onHw,stackCd);
            boolean fireCd=onCd||stackCd[0]||isItemOnCooldown(mc,net.minecraft.world.item.Items.FIRE_CHARGE);
            runtime.hwhelper().explosiveThingCooldown().onRightClick(
                id,name,lore,nbtType,onHw,slot,stack.getCount(),totalCount,fireCd,System.currentTimeMillis());
        }
        Settings.HwHelper hw=runtime.settings().hwhelper;
        if(FeaturePolicy.isBlocked("hwhelper.timers")||hw==null||!hw.enabled||hw.timers==null||!hw.timers.enabled)return;
        HwPvpAndEventsLogic.HwConsumableKind kind=HwPvpAndEventsLogic.classifyHwConsumable(id,name,lore);
        if(kind==null)return;
        if(onCd)return;
        hwPendingStackSnapshot=stack.copy();
        runtime.hwhelper().timerTracker().beginPendingUse(
            kind,slot,id,stack.getCount(),false,tx,ty,tz,hw.timers,System.currentTimeMillis());
    }
    public static void onUseHandItem(Player player,net.minecraft.world.InteractionHand hand){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(mc==null||player!=mc.player||runtime==null||hand==null)return;
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        int slot=hand==net.minecraft.world.InteractionHand.OFF_HAND?40:@@GET_SELECTED_SLOT@@;
        registerPendingHwUse(mc,runtime,player,slot,player.getItemInHand(hand),player.getX(),player.getY(),player.getZ());
    }
    public static void onUseHandItemOn(net.minecraft.client.player.LocalPlayer player,net.minecraft.world.InteractionHand hand,net.minecraft.world.phys.BlockHitResult hit){
        Minecraft mc=Minecraft.getInstance();ClientRuntime runtime=ClientRuntime.get();
        if(mc==null||player!=mc.player||runtime==null||hand==null||hit==null)return;
        if(mc.level!=null&&!player.isShiftKeyDown()){
            net.minecraft.world.level.block.Block blk=mc.level.getBlockState(hit.getBlockPos()).getBlock();
            if(blk instanceof net.minecraft.world.level.block.BaseEntityBlock
                ||blk instanceof net.minecraft.world.level.block.CraftingTableBlock
                ||blk instanceof net.minecraft.world.level.block.AnvilBlock
                ||blk instanceof net.minecraft.world.level.block.EnderChestBlock){
                return;
            }
        }
        net.minecraft.world.entity.player.Inventory inv=@@PLAYER_INVENTORY@@;
        int slot=hand==net.minecraft.world.InteractionHand.OFF_HAND?40:@@GET_SELECTED_SLOT@@;
        net.minecraft.core.BlockPos bp=hit.getBlockPos();
        registerPendingHwUse(mc,runtime,player,slot,player.getItemInHand(hand),bp.getX()+0.5,bp.getY()+1.0,bp.getZ()+0.5);
    }
    @@HITBOX_RENDER@@
}
