package dev.nightclient.platform.mixin;
import dev.nightclient.platform.WorldFeatureBridge;
import @@COMMAND_OWNER@@;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.@@COMMAND_CALLBACK_TYPE@@;
@Mixin(@@COMMAND_SHORT@@.class)
public abstract class CommandFixMixin {
    @Unique private String nightclient$source;
    @Unique private String nightclient$rewritten;
    @Unique private boolean nightclient$active;
    @Unique private boolean nightclient$historySaved;

    @ModifyVariable(method="@@COMMAND_HOOK@@",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private String nightclient$command(String original){
        if(nightclient$active)return nightclient$rewritten;
        String next=nightclient$prepareCommand(original);
        nightclient$source=original;
        nightclient$rewritten=next;
        nightclient$active=true;
        nightclient$historySaved=false;
        return next;
    }

    @ModifyVariable(method="@@COMMAND_HOOK@@",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private boolean nightclient$addToChat(boolean addToChat){
        if(!nightclient$active||!addToChat)return addToChat;
        String orig=nightclient$source;
        String next=nightclient$rewritten;
        if(nightclient$shouldSuppressHistory(orig,next)){
            nightclient$historySaved=true;
            return false;
        }
        if(orig!=null&&next!=null&&(next.isEmpty()||!next.equals(orig))){
            WorldFeatureBridge.addRecentChat(orig);
            nightclient$historySaved=true;
            return false;
        }
        return addToChat;
    }

    @Inject(method="@@COMMAND_HOOK@@",at=@At("HEAD"),cancellable=true)
    private void nightclient$intercept(String command,boolean addToChat,@@COMMAND_CALLBACK_PARAM@@ callback){
        String orig;
        String next;
        boolean saved;
        if(nightclient$active){
            orig=nightclient$source;
            next=nightclient$rewritten;
            saved=nightclient$historySaved;
            nightclient$active=false;
            nightclient$source=null;
            nightclient$rewritten=null;
            nightclient$historySaved=false;
        }else{
            orig=command;
            next=nightclient$prepareCommand(command);
            saved=false;
            nightclient$source=orig;
            nightclient$rewritten=next;
            nightclient$active=true;
            nightclient$historySaved=false;
        }
        if(next!=null&&next.isEmpty()){
            if(addToChat&&!saved&&orig!=null&&!nightclient$shouldSuppressHistory(orig,next))WorldFeatureBridge.addRecentChat(orig);
            nightclient$active=false;
            nightclient$source=null;
            nightclient$rewritten=null;
            nightclient$historySaved=false;
            @@COMMAND_CANCEL@@
        }
    }

    @Inject(method="@@COMMAND_HOOK@@",at=@At("RETURN"))
    private void nightclient$cleanup(String command,boolean addToChat,@@COMMAND_CALLBACK_PARAM@@ callback){
        nightclient$active=false;
        nightclient$source=null;
        nightclient$rewritten=null;
        nightclient$historySaved=false;
    }

    @Unique
    private String nightclient$prepareCommand(String command){
        return WorldFeatureBridge.fixCommand(command,()->((@@COMMAND_SHORT@@)(Object)this).handleChatInput(command,false));
    }

    @Unique
    private static boolean nightclient$shouldSuppressHistory(String orig,String next){
        dev.nightclient.runtime.ClientRuntime runtime=dev.nightclient.runtime.ClientRuntime.get();
        if(runtime==null||dev.nightclient.config.FeaturePolicy.isBlocked("protect"))return false;
        dev.nightclient.config.Settings.Protect protect=runtime.settings().protect;
        if(protect==null||!protect.enabled||!protect.maskPasswords)return false;
        return nightclient$isSensitiveCommand(orig,protect)||nightclient$isSensitiveCommand(next,protect);
    }

    @Unique
    private static boolean nightclient$isSensitiveCommand(String text,dev.nightclient.config.Settings.Protect protect){
        if(text==null)return false;
        String trimmed=text.trim();
        if(trimmed.isEmpty()||trimmed.charAt(0)!='/')return false;
        if(nightclient$matchesSensitiveCommand(trimmed,protect))return true;
        String normalized=dev.nightclient.config.CommandLayoutFix.fix(trimmed);
        return normalized!=null&&!normalized.equals(trimmed)&&nightclient$matchesSensitiveCommand(normalized,protect);
    }

    @Unique
    private static boolean nightclient$matchesSensitiveCommand(String trimmed,dev.nightclient.config.Settings.Protect protect){
        int end=1;
        while(end<trimmed.length()&&!Character.isWhitespace(trimmed.charAt(end)))end++;
        if(end<=1)return false;
        String head=trimmed.substring(1,end).toLowerCase(java.util.Locale.ROOT);
        int colon=head.lastIndexOf(':');
        String name=colon>=0?head.substring(colon+1):head;
        if("login".equals(name)||"l".equals(name)||"reg".equals(name)||"register".equals(name)
            ||"changepass".equals(name)||"changepassword".equals(name)||"cp".equals(name)
            ||"auth".equals(name)||"2fa".equals(name)||"pin".equals(name)){
            return true;
        }
        String masked=dev.nightclient.config.DisplayProtection.maskPasswordInput(trimmed,protect);
        return masked!=null&&!masked.equals(trimmed);
    }
}
