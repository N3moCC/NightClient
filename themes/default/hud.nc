style class ph-frame {
  blur = "{{= theme.effects.backgroundBlur}}"
  let ph-fit = "max(.25,min(1,(viewportWidth-24)/936,(viewportHeight-20)/520))"
  let ph-top = "hudEditing ? 42 : 10"
  let ph-cw = "hud.width==148 ? max(126,maxRowTextWidth('cooldownRows',hud.names ? 'name' : '',hud.time ? 'remainingSeconds|cooldown-precise' : '',6.8*hud.fontScale,'studio-sans-medium')+(hud.icons ? min(11,9.5*hud.iconScale)+4 : 0)+30) : max(116,hud.width)"
  let ph-tn = "min(retainedCount('tntRows'),max(1,floor((tnt.height-28)/18)))"
  let ph-th = "retainedCount('tntRows')==0 ? 28 : 28+vars.ph_tn*18+4"
  let ph-ts = "max(.01,min(tnt.scale*menu.hudScale*((tnt.layoutOrder==0 && tnt.scale==1 && tnt.anchorX==0 && tnt.anchorY==0 && tnt.offsetX==20 && tnt.offsetY==90) ? vars.ph_fit : 1),(width-16)/max(132,tnt.width),(height-16)/vars.ph_th))"
  let ph-ping-w = "max(46,textWidth(pingData.pingText,6.9,'geist-mono')+26)"
  let ph-fps-w = "max(50,textWidth(fpsData.text,6.9,'geist-mono')+26)"
  let ph-cd-rows = "min(retainedCount('cooldownRows'),hud.maxVisible)"
  let ph-cd-h = "vars.ph_cd_rows==0 ? (hud.showHeader ? 28 : 10) : (hud.showHeader ? 28 : 6)+(hud.horizontal ? 1 : vars.ph_cd_rows)*max(14,15*hud.rowHeight/38)+(hud.horizontal ? 0 : max(0,vars.ph_cd_rows-1)*max(0,hud.spacing)*.4)+5"
  let ph-cd-s = "max(.01,min(hud.scale*menu.hudScale*((hud.layoutOrder==0 && hud.scale==1 && hud.anchorX==1 && hud.anchorY==0 && hud.offsetX==-20 && hud.offsetY==90) ? vars.ph_fit : 1),(width-16)/vars.ph_cw,(height-16)/vars.ph_cd_h))"
  position = absolute; layout = absolute; padding = 0px; overflow = hidden
  background = "{{= vars.h_surface}}"
  tintOpacity = -1; backgroundOpacity = "{{= vars.o}}"; surfaceOpacity = "{{= theme.surfaceOpacity}}"; raisedOpacity = "{{= theme.raisedOpacity}}"
  borderWidth = "{{= .65*vars.s}}"; borderColor = "{{= (vars.is_light ? '#0F172A20' : '#FFFFFF1C')}}"
  fontFamily = studio-sans; color = "{{= vars.d_text}}"
  animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 190ms; exitDuration = 140ms
  transitionDuration = 180ms; easing = "spring-snappy"; animateLayout = true; animateValue = true; hoverScale = 1; pressScale = 1
}

style class ph-title { position = absolute; padding = 0px; fontFamily = studio-sans-medium; fontSize = "{{= 7.3*vars.s}}"; color = "{{= vars.d_text}}"; textOverflow = ellipsis; enterOpacity = 100%; enterOffsetY = 0px }
style class ph-label { position = absolute; padding = 0px; fontFamily = studio-sans; fontSize = "{{= 6.8*vars.s}}"; color = "{{= vars.d_subtle}}"; textOverflow = marquee; fadeWidth = "{{= 3*vars.s}}"; scrollSpeed = 12; scrollPause = 2400ms; enterOpacity = 100%; enterOffsetY = 0px }
style class ph-pill-val { textMotion = numeric; position = absolute; padding = 0px; fontFamily = geist-mono; fontSize = "{{= 5.9*vars.s}}"; color = "{{= vars.d_text}}"; textOverflow = ellipsis; textAlign = center; enterOpacity = 100%; enterOffsetY = 0px; animateValue = true; transitionDuration = 150ms }
style class ph-val { textMotion = numeric; position = absolute; padding = 0px; fontFamily = geist-mono; fontSize = "{{= 6.6*vars.s}}"; color = "{{= vars.d_text}}"; textOverflow = ellipsis; enterOpacity = 100%; enterOffsetY = 0px; animateValue = true; transitionDuration = 150ms }
style class ph-small { position = absolute; padding = 0px; fontFamily = studio-sans-medium; fontSize = "{{= 5.8*vars.s}}"; color = "{{= vars.d_muted_opaque}}"; textOverflow = ellipsis; enterOpacity = 100%; enterOffsetY = 0px }
style class ph-row { position = absolute; layout = absolute; padding = 0px; animateEnter = true; enterOpacity = 0%; enterOffsetY = 2px; enterDuration = 170ms; exitDuration = 130ms; animationStagger = 10ms; transitionDuration = 170ms; easing = "spring-snappy"; animateLayout = true; animateValue = true }

hud (auto-layout = "true") {
  layout = absolute; width = 100%; height = 100%; enterOpacity = 100%; enterOffsetY = 0px
  watermark (id = "watermark", source = "game")
  cooldowns (id = "cooldowns", source = "game")
  minimap (id = "minimap", source = "game")
  inventory (id = "inventory", source = "game")
  tnt (id = "tnt", source = "game")
  armor (id = "armor", source = "game")
  potions (id = "potions", source = "game")
  effectAlert (id = "effectAlert", source = "game")
  target (id = "target", source = "game")
  crosshair (id = "crosshair", source = "game")
  scoreboard (id = "scoreboard", source = "game")
  keystrokes (id = "keystrokes", source = "game")
  coordinates (id = "coordinates", source = "game")
  ping (id = "ping", source = "game")
  fps (id = "fps", source = "game")
  betterChat (id = "betterChat", source = "game")
  music (id = "music", source = "game")
}

component "hud.watermark" {
  panel (id = "watermark-frame", style = "ph-frame", if = "{{= hudEditing || watermark.enabled}}") {
    let isToast = "watermarkData.toastActive"
    let isMin = "watermark.style=='minimal'"
    let isIsland = "watermark.style=='island'"
    let brandW = "textWidth(watermarkData.brand,7.2,'studio-sans-medium')"
    let srvW = "watermarkData.hasServer ? min(150,textWidth(watermarkData.server,6.7,'studio-sans')) : 0"
    let clkW = "watermarkData.hasClock ? textWidth(watermarkData.clock,6.7,'studio-sans') : 0"
    let telW = "(watermarkData.hasServer ? 12.5 + vars.srvW : 0) + (watermarkData.hasClock ? 12.5 + vars.clkW : 0)"
    let baseW = "(vars.isMin ? 33 : 35) + vars.brandW + vars.telW"
    let badgeW = "len(watermarkData.toastBadge)>0 ? max(24,textWidth(watermarkData.toastBadge,5.8,'studio-sans-medium')+12) : 0"
    let toastW = "max(122, 30 + textWidth(watermarkData.toastTitle,7.1,'studio-sans-medium') + (vars.badgeW>0 ? vars.badgeW + 14 : 12))"
    let w = "clamp(vars.isToast ? vars.toastW : vars.baseW, 78, 340)"
    let h = "vars.isMin ? 21 : 24"
    let o = "watermark.opacity*vars.h_glass_o"
    let edge = "watermark.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(watermark.scale*menu.hudScale,(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    hudScale = "{{= vars.s}}"
    anchorX = "{{= watermark.anchorX}}"
    x = "{{= clamp(watermark.anchorX*width + watermark.offsetX, vars.edge + vars.w*vars.s*watermark.anchorX, max(vars.edge + vars.w*vars.s*watermark.anchorX, width - vars.edge - vars.w*vars.s*(1-watermark.anchorX)))}}"
    y = "{{= clamp(watermark.anchorY*(height-vars.h*vars.s)+watermark.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"
    borderRadius = "{{= (watermark.style=='pill' ? max(vars.r_card,vars.h/2) : vars.r_card)*vars.s}}"
    background = "{{= watermark.background ? vars.h_surface : '#00000000'}}"
    borderWidth = "{{= watermark.background ? .65*vars.s : 0}}"
    borderColor = "{{= vars.isToast ? alphaColor(watermarkData.toastColor,.50) : (vars.is_light ? '#0F172A20' : '#FFFFFF1E')}}"
    layoutReflow = true; easing = "spring-snappy"; transitionDuration = 200ms

    // Persistent brand mark so it never double-renders or ghosts during Normal <-> Toast morph
    icon (src = "nightclient-mark") { position = absolute; x = "{{= 9.5*vars.s}}"; y = "{{= ((vars.h-10.5)/2)*vars.s}}"; width = "{{= 10.5*vars.s}}"; height = "{{= 10.5*vars.s}}"; color = "{{= vars.d_text}}" }

    // Normal Watermark / Dynamic Island state (1:1 with .hud-island in styles.css, unified vector dot separators!)
    div (if = "{{= !vars.isToast}}") {
      let srvX = "36.5 + vars.brandW"
      let clkDotX = "watermarkData.hasServer ? (vars.srvX + vars.srvW + 5.2) : (29.5 + vars.brandW)"
      let clkX = "watermarkData.hasServer ? (vars.clkDotX + 7.2) : (36.5 + vars.brandW)"
      position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; layout = absolute
      exitDuration = 0ms; enterDuration = 120ms; enterOpacity = 0%; animateEnter = true
      text "{{watermarkData.brand}}" {
        position = absolute; x = "{{= 24*vars.s}}"; y = 0px; width = "{{= (vars.brandW+4)*vars.s}}"; height = 100%
        fontFamily = studio-sans-medium; fontSize = "{{= 7.2*vars.s}}"; color = "{{= vars.d_text}}"
      }
      circle (if = "watermarkData.hasServer") {
        position = absolute; x = "{{= (29.5+vars.brandW)*vars.s}}"; y = "{{= ((vars.h-2.2)/2)*vars.s}}"; width = "{{= 2.2*vars.s}}"; height = "{{= 2.2*vars.s}}"
        fill = "{{= vars.d_dim}}"
      }
      text "{{watermarkData.server}}" (if = "watermarkData.hasServer") {
        position = absolute; x = "{{= vars.srvX*vars.s}}"; y = 0px; width = "{{= (vars.srvW+2)*vars.s}}"; height = 100%
        fontFamily = studio-sans; fontSize = "{{= 6.7*vars.s}}"; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis
      }
      circle (if = "watermarkData.hasClock") {
        position = absolute; x = "{{= vars.clkDotX*vars.s}}"; y = "{{= ((vars.h-2.2)/2)*vars.s}}"; width = "{{= 2.2*vars.s}}"; height = "{{= 2.2*vars.s}}"
        fill = "{{= vars.d_dim}}"
      }
      text "{{watermarkData.clock}}" (if = "watermarkData.hasClock") {
        textMotion = numeric
        position = absolute; x = "{{= vars.clkX*vars.s}}"; y = 0px; width = "{{= (vars.clkW+4)*vars.s}}"; height = 100%
        fontFamily = studio-sans; fontSize = "{{= 6.7*vars.s}}"; color = "{{= vars.d_subtle}}"
      }
    }

    // Dynamic Island Live Alert / Toggle Morph state
    div (if = "{{= vars.isToast}}") {
      position = absolute; x = 0px; y = 0px; width = 100%; height = 100%
      layout = row; align = center; padding = 0px; gap = 0px
      exitDuration = 0ms; enterDuration = 120ms; enterOpacity = 0%; animateEnter = true
      spacer { width = "{{= 24*vars.s}}"; height = 1px }
      text "{{watermarkData.toastTitle}}" {
        grow = 1; minWidth = 0px; height = 100%; padding = 0px
        fontFamily = studio-sans-medium; fontSize = "{{= 7.1*vars.s}}"; color = "{{= vars.d_text}}"; textOverflow = ellipsis
      }
      spacer (if = "{{= vars.badgeW>0}}") { width = "{{= 6*vars.s}}"; height = 1px }
      panel (if = "{{= vars.badgeW>0}}") {
        width = "{{= vars.badgeW*vars.s}}"; height = "{{= 14*vars.s}}"
        background = "{{= alphaColor(watermarkData.toastColor,.18)}}"; borderRadius = "{{= min(vars.r_sm,7)*vars.s}}"
        borderWidth = 0px; exitDuration = 0ms
        text "{{watermarkData.toastBadge}}" {
          position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; textAlign = center
          fontFamily = studio-sans-medium; fontSize = "{{= 5.8*vars.s}}"; color = "{{= watermarkData.toastColor}}"
        }
      }
      spacer { width = "{{= 6.5*vars.s}}"; height = 1px }
    }
  }
}

component "hud.cooldowns" {
  panel (id = "cooldowns-frame", style = "ph-frame", if = "{{= hudEditing || (hud.enabled && (!hud.hideWhenEmpty || retainedCount('cooldownRows')>0))}}") {
    let w = "hud.horizontal ? max(1,min(retainedCount('cooldownRows'),hud.maxVisible))*vars.ph_cw+max(0,min(retainedCount('cooldownRows'),hud.maxVisible)-1)*max(0,hud.spacing)*.4 : vars.ph_cw"
    let rh = "max(14,15*hud.rowHeight/38)"
    let rows = "min(retainedCount('cooldownRows'),hud.maxVisible)"
    let h = "vars.rows==0 ? (hud.showHeader ? 28 : 10) : (hud.showHeader ? 28 : 6)+(hud.horizontal ? 1 : vars.rows)*vars.rh+(hud.horizontal ? 0 : max(0,vars.rows-1)*max(0,hud.spacing)*.4)+5"
    let o = "hud.opacity*vars.h_glass_o"
    let edge = "hud.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(hud.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "hud.layoutOrder==0 && hud.scale==1 && hud.anchorX==1 && hud.anchorY==0 && hud.offsetX==-20 && hud.offsetY==90"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? width-vars.w*vars.s-10 : hud.anchorX*(width-vars.w*vars.s)+hud.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? 38 : hud.anchorY*(height-vars.h*vars.s)+hud.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= hud.background ? vars.h_surface : '#00000000'}}"; borderWidth = "{{= hud.background ? .65*vars.s : 0}}"

    icon (src = "cooldowns", if = "hud.showHeader") { position = absolute; x = "{{= 8.5*vars.s}}"; y = "{{= 6*vars.s}}"; width = "{{= 10*vars.s}}"; height = "{{= 10*vars.s}}"; color = "{{= vars.d_muted}}" }
    text "{{i18n.hud.cooldowns.title}}" (style = "ph-title", if = "hud.showHeader") { x = "{{= 22*vars.s}}"; y = "{{= 7.35*vars.s}}"; width = "{{= (vars.w-30)*vars.s}}"; height = "{{= 7.3*vars.s}}" }
    rect (if = "{{= hud.showHeader && vars.rows>0}}") { position = absolute; x = 0px; y = "{{= 22*vars.s}}"; width = 100%; height = "{{= .65*vars.s}}"; fill = "{{= vars.d_hairline}}" }

    repeat (source = "cooldownRows", as = "r", key = "{{r.key}}") {
      retainExit = true; exitDuration = 140ms; position = absolute; layout = absolute; width = 100%; height = 100%
      div (style = "ph-row", if = "{{= index<hud.maxVisible}}") {
        let fs = "min(vars.rh-5,6.8*hud.fontScale)"
        let is = "min(vars.rh-3,9.5*hud.iconScale)"
        let tx = "hud.icons ? 8.5+vars.is+3.5 : 8.5"
        let timew = "hud.time ? min(max(22,textWidth(format(r.remainingSeconds,'cooldown-precise'),vars.fs,'geist-mono')+4),max(0,vars.ph_cw-vars.tx-10)) : 0"
        x = "{{= (hud.horizontal ? index*(vars.ph_cw+max(0,hud.spacing)*.4) : 0)*vars.s}}"
        y = "{{= ((hud.showHeader ? 28 : 6)+(hud.horizontal ? 0 : index*(vars.rh+max(0,hud.spacing)*.4)))*vars.s}}"
        width = "{{= vars.ph_cw*vars.s}}"; height = "{{= vars.rh*vars.s}}"
        item (src = "{{r.itemId}}", if = "hud.icons") { position = absolute; x = "{{= 8.5*vars.s}}"; y = "{{= (vars.rh-vars.is)/2*vars.s}}"; width = "{{= vars.is*vars.s}}"; height = "{{= vars.is*vars.s}}" }
        text "{{r.name}}" (style = "ph-label dfh-label", if = "hud.names") { x = "{{= vars.tx*vars.s}}"; y = "{{= (vars.rh-vars.fs)/2*vars.s}}"; width = "{{= max(0,vars.ph_cw-vars.tx-vars.timew-12)*vars.s}}"; height = "{{= vars.fs*vars.s}}"; fontSize = "{{= vars.fs*vars.s}}" }
        text "{{r.remainingSeconds|cooldown-precise}}" (style = "ph-val", if = "hud.time") {
          right = "{{= 8.5*vars.s}}"; y = "{{= (vars.rh-vars.fs)/2*vars.s}}"; width = "{{= vars.timew*vars.s}}"; height = "{{= vars.fs*vars.s}}"
          fontSize = "{{= vars.fs*vars.s}}"; textAlign = right
          color = "{{= r.remainingSeconds<=1.5 ? vars.d_danger : vars.d_text}}"
        }
        div (if = "hud.progress") { position = absolute; x = "{{= vars.tx*vars.s}}"; bottom = 0px; width = "{{= max(0,vars.ph_cw-vars.tx-vars.timew-12)*vars.s}}"; height = "{{= max(.8,min(1.6,hud.progressHeight*.42))*vars.s}}"
          rect { position = absolute; width = 100%; height = 100%; radius = "{{= .6*vars.s}}"; fill = "{{= vars.h_bg}}" }
          rect { position = absolute; width = "{{= clamp(r.fraction,0,1)*100}}%"; height = 100%; radius = "{{= .6*vars.s}}"; fill = "{{= r.remainingSeconds<=1.5 ? vars.d_danger : vars.d_accent}}" }
        }
      }
    }
  }
}

component "hud.potions" {
  panel (id = "potions-frame", style = "ph-frame", if = "{{= hudEditing || (potions.enabled && (!potions.hideWhenEmpty || retainedCount('potionRows')>0))}}") {
    let van = "potions.format=='vanilla'"
    let pills = "potions.format=='pills'"
    let compact = "potions.format=='compact'"
    let framed = "!vars.van && !vars.pills"
    let hasHead = "vars.framed && !vars.compact"
    let vanCount = "max(1,retainedCount('potionRows'))"
    let vanCellW = "potions.horizontal ? (potions.time ? 26 : 24) : (potions.time ? 54 : 24)"
    let vanCellH = "potions.horizontal ? (potions.time ? 34 : 24) : 24"
    let rh = "vars.compact ? 12.5 : vars.pills ? 17 : 14"
    let rgap = "vars.compact ? 2 : vars.pills ? 3.5 : 3"
    let topY = "vars.hasHead ? 28 : vars.compact ? 5 : 0"
    let botPad = "vars.hasHead ? 6 : vars.compact ? 5 : 0"
    let rows = "retainedCount('potionRows')"
    let w = "vars.van ? (potions.horizontal ? vars.vanCount*vars.vanCellW+(vars.vanCount-1)*3 : vars.vanCellW) : max(vars.compact ? 122 : 136,potions.width)"
    let h = "vars.van ? (potions.horizontal ? vars.vanCellH : vars.vanCount*vars.vanCellH+(vars.vanCount-1)*3) : (vars.rows==0 ? (vars.hasHead ? 28 : vars.pills ? 17 : 20) : vars.topY+vars.rows*vars.rh+max(0,vars.rows-1)*vars.rgap+vars.botPad)"
    let o = "potions.opacity*vars.h_glass_o"
    let edge = "potions.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(potions.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "potions.layoutOrder==0 && potions.scale==1 && potions.anchorX==0 && potions.anchorY==0 && potions.offsetX==20 && potions.offsetY==196"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? 10 : potions.anchorX*(width-vars.w*vars.s)+potions.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? vars.ph_top+((hudEditing || (tnt.enabled && vars.ph_tn>0)) ? vars.ph_th*vars.ph_ts+8 : 0) : potions.anchorY*(height-vars.h*vars.s)+potions.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"
    borderRadius = "{{= (vars.framed ? vars.r_card : 0)*vars.s}}"
    blur = "{{= vars.framed ? theme.effects.backgroundBlur : false}}"
    background = "{{= vars.framed ? vars.h_surface : '#00000000'}}"
    borderWidth = "{{= vars.framed ? .65*vars.s : 0}}"

    icon (src = "potions", if = "{{= vars.hasHead}}") { position = absolute; x = "{{= 8.5*vars.s}}"; y = "{{= 6*vars.s}}"; width = "{{= 10*vars.s}}"; height = "{{= 10*vars.s}}"; color = "{{= vars.d_muted}}" }
    text "{{i18n.hud.potions.title}}" (style = "ph-title", if = "{{= vars.hasHead}}") { x = "{{= 22*vars.s}}"; y = "{{= 7.35*vars.s}}"; width = "{{= (vars.w-30)*vars.s}}"; height = "{{= 7.3*vars.s}}" }
    rect (if = "{{= vars.hasHead && vars.rows>0}}") { position = absolute; x = 0px; y = "{{= 22*vars.s}}"; width = 100%; height = "{{= .65*vars.s}}"; fill = "{{= vars.d_hairline}}" }
    panel (if = "{{= vars.pills && vars.rows==0 && hudEditing}}") {
      position = absolute; x = 0px; y = 0px; width = 100%; height = "{{= 17*vars.s}}"
      background = "{{= vars.h_surface}}"; backgroundOpacity = "{{= vars.o}}"; borderRadius = "{{= vars.r_card*vars.s}}"; borderWidth = "{{= .65*vars.s}}"; borderColor = "{{= (vars.is_light ? '#0F172A20' : '#FFFFFF20')}}"
      icon (src = "potions") { position = absolute; x = "{{= 7*vars.s}}"; y = "{{= 4*vars.s}}"; width = "{{= 9*vars.s}}"; height = "{{= 9*vars.s}}"; color = "{{= vars.d_muted}}" }
      text "{{i18n.hud.potions.title}}" (style = "ph-label") { x = "{{= 19*vars.s}}"; y = "{{= 5.1*vars.s}}"; width = "{{= (vars.w-28)*vars.s}}"; height = "{{= 6.8*vars.s}}" }
    }

    repeat (source = "potionRows", as = "r", key = "{{r.id}}") {
      retainExit = true; exitDuration = 140ms; position = absolute; layout = absolute; width = 100%; height = 100%
      div (style = "ph-row", if = "{{= vars.framed}}") {
        let padX = "vars.compact ? 6.5 : 8.5"
        let tx = "potions.icons ? (vars.padX + 9.5) : vars.padX"
        let timeStr = "r.infinite ? '\u221e' : format(r.durationSeconds,'effect-clock')"
        let tw = "potions.time ? min(max(24,textWidth(vars.timeStr,6.4,'geist-mono')+4),max(0,vars.w-vars.tx-10)) : 0"
        x = 0px; y = "{{= (vars.topY+index*(vars.rh+vars.rgap))*vars.s}}"; width = 100%; height = "{{= vars.rh*vars.s}}"
        circle (if = "potions.icons") { position = absolute; x = "{{= (vars.padX-.8)*vars.s}}"; y = "{{= ((vars.rh-6.4)/2)*vars.s}}"; width = "{{= 6.4*vars.s}}"; height = "{{= 6.4*vars.s}}"; fill = "{{= alphaColor(r.color,.22)}}" }
        circle (if = "potions.icons") { position = absolute; x = "{{= (vars.padX+.3)*vars.s}}"; y = "{{= ((vars.rh-4.2)/2)*vars.s}}"; width = "{{= 4.2*vars.s}}"; height = "{{= 4.2*vars.s}}"; fill = "{{r.color}}" }
        text "{{= r.name + (potions.level && r.amplifier>0 ? ' ' + r.levelText : '')}}" (style = "ph-label dfh-label") { x = "{{= vars.tx*vars.s}}"; y = "{{= (vars.rh-6.8)/2*vars.s}}"; width = "{{= max(0,vars.w-vars.tx-vars.tw-12)*vars.s}}"; height = "{{= 6.8*vars.s}}" }
        text "{{= vars.timeStr}}" (style = "ph-val", if = "potions.time") {
          right = "{{= vars.padX*vars.s}}"; y = "{{= (vars.rh-6.4)/2*vars.s}}"; width = "{{= vars.tw*vars.s}}"; height = "{{= 6.4*vars.s}}"
          fontSize = "{{= 6.4*vars.s}}"; textAlign = right
          color = "{{= !r.infinite && r.durationSeconds<=10 ? vars.d_danger : vars.d_text}}"
        }
      }
      panel (style = "ph-row", if = "{{= vars.pills}}") {
        let tx = "potions.icons ? 17.5 : 8.5"
        let timeStr = "r.infinite ? '\u221e' : format(r.durationSeconds,'effect-clock')"
        let tw = "potions.time ? min(max(26,textWidth(vars.timeStr,6.2,'geist-mono')+6),max(0,vars.w-vars.tx-12)) : 0"
        x = 0px; y = "{{= (index*(vars.rh+vars.rgap))*vars.s}}"; width = 100%; height = "{{= vars.rh*vars.s}}"
        blur = "{{= theme.effects.backgroundBlur}}"
        background = "{{= vars.h_surface}}"; tintOpacity = -1; backgroundOpacity = "{{= vars.o}}"; surfaceOpacity = 100%; raisedOpacity = 100%
        borderRadius = "{{= vars.r_card*vars.s}}"; borderWidth = "{{= .65*vars.s}}"; borderColor = "{{= (vars.is_light ? '#0F172A20' : '#FFFFFF20')}}"
        circle (if = "potions.icons") { position = absolute; x = "{{= 6.7*vars.s}}"; y = "{{= ((vars.rh-6.4)/2)*vars.s}}"; width = "{{= 6.4*vars.s}}"; height = "{{= 6.4*vars.s}}"; fill = "{{= alphaColor(r.color,.22)}}" }
        circle (if = "potions.icons") { position = absolute; x = "{{= 7.8*vars.s}}"; y = "{{= ((vars.rh-4.2)/2)*vars.s}}"; width = "{{= 4.2*vars.s}}"; height = "{{= 4.2*vars.s}}"; fill = "{{r.color}}" }
        text "{{= r.name + (potions.level && r.amplifier>0 ? ' ' + r.levelText : '')}}" (style = "ph-label dfh-label") { x = "{{= vars.tx*vars.s}}"; y = "{{= (vars.rh-6.8)/2*vars.s}}"; width = "{{= max(0,vars.w-vars.tx-vars.tw-12)*vars.s}}"; height = "{{= 6.8*vars.s}}" }
        text "{{= vars.timeStr}}" (style = "ph-val", if = "potions.time") {
          right = "{{= 7.5*vars.s}}"; y = "{{= (vars.rh-6.2)/2*vars.s}}"; width = "{{= vars.tw*vars.s}}"; height = "{{= 6.2*vars.s}}"; fontSize = "{{= 6.2*vars.s}}"; textAlign = right
          color = "{{= !r.infinite && r.durationSeconds<=10 ? vars.d_danger : vars.d_text}}"
        }
      }
      div (style = "ph-row", if = "potions.format=vanilla") {
        let rightAligned = "!potions.horizontal && potions.anchorX>.5"
        let boxX = "potions.horizontal ? (vars.vanCellW-24)/2 : (vars.rightAligned && potions.time ? 30 : 0)"
        let timeX = "potions.horizontal ? 0 : (vars.rightAligned ? 0 : 27)"
        let timeY = "potions.horizontal ? 25.5 : 7.5"
        let timeW = "potions.horizontal ? vars.vanCellW : 27"
        x = "{{= (potions.horizontal ? index*(vars.vanCellW+3) : 0)*vars.s}}"; y = "{{= (potions.horizontal ? 0 : index*(vars.vanCellH+3))*vars.s}}"; width = "{{= vars.vanCellW*vars.s}}"; height = "{{= vars.vanCellH*vars.s}}"
        sprite (src = "minecraft:hud/effect_background", u = "0", v = "0", region-width = "24", region-height = "24", source-width = "24", source-height = "24") { position = absolute; x = "{{= vars.boxX*vars.s}}"; y = 0px; width = "{{= 24*vars.s}}"; height = "{{= 24*vars.s}}"; color = "{{= alphaColor('#FFFFFF',max(.2,potions.opacity))}}" }
        image (src = "{{r.texture}}") { position = absolute; x = "{{= (vars.boxX+3)*vars.s}}"; y = "{{= 3*vars.s}}"; width = "{{= 18*vars.s}}"; height = "{{= 18*vars.s}}"; color = #FFFFFF }
        panel (if = "{{= potions.level && r.amplifier>0}}") { position = absolute; layout = absolute; padding = 0px; x = "{{= (vars.boxX+11)*vars.s}}"; y = "{{= 1.5*vars.s}}"; width = "{{= 11.5*vars.s}}"; height = "{{= 6.8*vars.s}}"; background = #0B0E14A8; borderRadius = "{{= min(vars.r_sm,2.2)*vars.s}}"; borderWidth = 0px; enterOpacity = 100%; enterOffsetY = 0px; transitionDuration = 0ms
          text "{{r.levelText}}" (style = "ph-small") { x = 0px; y = "{{= .6*vars.s}}"; width = 100%; height = "{{= 5.6*vars.s}}"; fontSize = "{{= 5.2*vars.s}}"; textAlign = center; color = #FFFFFF }
        }
        panel (if = "potions.time") { position = absolute; layout = absolute; padding = 0px; x = "{{= vars.timeX*vars.s}}"; y = "{{= vars.timeY*vars.s}}"; width = "{{= vars.timeW*vars.s}}"; height = "{{= 8.5*vars.s}}"; background = #0B0E149E; borderRadius = "{{= min(vars.r_sm,3)*vars.s}}"; borderWidth = 0px; enterOpacity = 100%; enterOffsetY = 0px; transitionDuration = 0ms
          text "{{r.durationSeconds|effect-duration}}" (style = "ph-pill-val") { x = 0px; y = "{{= 1*vars.s}}"; width = 100%; height = "{{= 6.5*vars.s}}"; fontSize = "{{= 5.8*vars.s}}"; color = "{{= !r.infinite && r.durationSeconds<=10 ? '#FCA5A5' : '#F4F7FC'}}" }
        }
      }
    }
  }
}

component "hud.tnt" {
  panel (id = "tnt-frame", style = "ph-frame", if = "{{= hudEditing || (tnt.enabled && retainedCount('tntRows')>0)}}") {
    let w = "max(132,tnt.width)"; let h = "vars.ph_th"; let o = "tnt.opacity*vars.h_glass_o"
    let edge = "tnt.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(tnt.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "tnt.layoutOrder==0 && tnt.scale==1 && tnt.anchorX==0 && tnt.anchorY==0 && tnt.offsetX==20 && tnt.offsetY==90"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? 10 : tnt.anchorX*(width-vars.w*vars.s)+tnt.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? vars.ph_top : tnt.anchorY*(height-vars.h*vars.s)+tnt.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"

    icon (src = "tnt") { position = absolute; x = "{{= 8.5*vars.s}}"; y = "{{= 6*vars.s}}"; width = "{{= 10*vars.s}}"; height = "{{= 10*vars.s}}"; color = "{{= vars.d_danger}}" }
    text "{{i18n.hud.tnt.title}}" (style = "ph-title") { x = "{{= 22*vars.s}}"; y = "{{= 7.35*vars.s}}"; width = "{{= (vars.w-30)*vars.s}}"; height = "{{= 7.3*vars.s}}" }
    rect (if = "{{= retainedCount('tntRows')>0}}") { position = absolute; x = 0px; y = "{{= 22*vars.s}}"; width = 100%; height = "{{= .65*vars.s}}"; fill = "{{= vars.d_hairline}}" }

    repeat (source = "tntRows", as = "r", key = "{{r.id}}") {
      retainExit = true; exitDuration = 140ms; position = absolute; layout = absolute; width = 100%; height = 100%
      div (style = "ph-row", if = "{{= index<vars.ph_tn}}") {
        let barX = "tnt.showDistance ? 51 : 22.5"
        let barW = "max(18, vars.w - vars.barX - 38)"
        y = "{{= (28+index*18)*vars.s}}"; width = 100%; height = "{{= 16*vars.s}}"
        item (src = "minecraft:tnt") { position = absolute; x = "{{= 8.5*vars.s}}"; y = "{{= 3*vars.s}}"; width = "{{= 10*vars.s}}"; height = "{{= 10*vars.s}}" }
        text "{{r.distance|fixed:0}}{{i18n.hud.unit.distanceSymbol}}" (style = "ph-label dfh-label", if = "tnt.showDistance") { fontFamily = geist-mono; fontSize = "{{= 6.4*vars.s}}"; x = "{{= 22*vars.s}}"; y = "{{= 4.6*vars.s}}"; width = "{{= 27*vars.s}}"; height = "{{= 7*vars.s}}" }
        rect { position = absolute; x = "{{= vars.barX*vars.s}}"; y = "{{= 6.4*vars.s}}"; width = "{{= vars.barW*vars.s}}"; height = "{{= 3.2*vars.s}}"; radius = "{{= 1.6*vars.s}}"; fill = "{{= vars.h_bg}}" }
        rect { position = absolute; x = "{{= vars.barX*vars.s}}"; y = "{{= 6.4*vars.s}}"; width = "{{= vars.barW*clamp(r.seconds/4,0,1)*vars.s}}"; height = "{{= 3.2*vars.s}}"; radius = "{{= 1.6*vars.s}}"; fill = "{{= r.seconds<1.2 ? vars.d_danger : vars.d_warn}}" }
        text "{{r.seconds|duration}}" (style = "ph-val") {
          right = "{{= 8.5*vars.s}}"; y = "{{= 4.5*vars.s}}"; width = "{{= 30*vars.s}}"; height = "{{= 7*vars.s}}"
          fontSize = "{{= 6.5*vars.s}}"; textAlign = right; color = "{{= r.seconds<1.2 ? vars.d_danger : vars.d_subtle}}"
        }
      }
    }
  }
}

component "hud.target" {
  panel (id = "target-frame", style = "ph-frame", if = "{{= target.style!='zakohp' && (hudEditing || (target.enabled && retainedCount('targetRows')>0))}}") {
    let w = "max(134,target.width)"; let h = "max(46,min(target.height,84))"; let o = "target.opacity*vars.h_glass_o"
    let edge = "target.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(target.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "target.layoutOrder==0 && target.scale==1 && target.style=='card' && target.anchorX==.5 && target.anchorY==.5 && target.offsetX==0 && target.offsetY==64"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? width/2-vars.w*vars.s/2 : target.anchorX*(width-vars.w*vars.s)+target.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? height/2+40*vars.ph_fit : target.anchorY*(height-vars.h*vars.s)+target.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"

    text "{{i18n.hud.target.empty}}" (style = "ph-label", if = "{{= retainedCount('targetRows')==0}}") { x = "{{= 9*vars.s}}"; y = "{{= (vars.h-6.8)/2*vars.s}}"; width = "{{= (vars.w-18)*vars.s}}"; height = "{{= 6.8*vars.s}}"; color = "{{= vars.d_muted}}" }
    repeat (source = "targetRows", as = "r", key = "{{r.entityId}}") {
      retainExit = true; exitDuration = 180ms; position = absolute; layout = absolute; width = 100%; height = 100%
      let hpTxt = "format(r.health,'decimal:1')"
      let absTxt = "target.absorption && r.absorption>0 ? ' +' + format(r.absorption,'integer') : ''"
      let hpW = "textWidth(vars.hpTxt,6.4,'geist-mono')"
      let absW = "len(vars.absTxt)>0 ? textWidth(vars.absTxt,6.4,'geist-mono') : 0"
      rect { position = absolute; x = "{{= 6.5*vars.s}}"; y = "{{= 5.5*vars.s}}"; width = "{{= 23*vars.s}}"; height = "{{= 23*vars.s}}"; radius = "{{= min(vars.r_sm+0.5,vars.r_card)*vars.s}}"; fill = "{{= vars.h_bg}}"; stroke = "{{= vars.d_border_hi}}"; strokeWidth = "{{= .6*vars.s}}" }
      entity-head (source = "targetData") { position = absolute; x = "{{= 7*vars.s}}"; y = "{{= 6*vars.s}}"; width = "{{= 22*vars.s}}"; height = "{{= 22*vars.s}}"; radius = "{{= vars.r_sm*vars.s}}" }
      text "{{r.name}}" (style = "ph-title", format = "minecraft") { x = "{{= 34*vars.s}}"; y = "{{= 6.5*vars.s}}"; width = "{{= max(0,vars.w-70)*vars.s}}"; height = "{{= 8.5*vars.s}}"; fontSize = "{{= 7.6*vars.s}}" }
      text "{{= vars.hpTxt}}" (style = "ph-val") { textMotion = numeric; x = "{{= 34*vars.s}}"; y = "{{= 18*vars.s}}"; width = "{{= (vars.hpW+2)*vars.s}}"; height = "{{= 7*vars.s}}"; fontSize = "{{= 6.4*vars.s}}"; color = "{{= r.fraction<.25 ? vars.d_danger : vars.d_text}}" }
      text "{{= vars.absTxt}}" (style = "ph-val", if = "{{= len(vars.absTxt)>0}}") { x = "{{= (34+vars.hpW)*vars.s}}"; y = "{{= 18*vars.s}}"; width = "{{= (vars.absW+2)*vars.s}}"; height = "{{= 7*vars.s}}"; fontSize = "{{= 6.4*vars.s}}"; color = "{{= vars.d_warn}}" }
      text " hp" (style = "ph-val") { x = "{{= (34+vars.hpW+vars.absW)*vars.s}}"; y = "{{= 18*vars.s}}"; width = "{{= 16*vars.s}}"; height = "{{= 7*vars.s}}"; fontSize = "{{= 6.4*vars.s}}"; color = "{{= vars.d_muted}}" }
      text "{{r.distance|fixed:1}} {{i18n.hud.unit.distanceSymbol}}" (style = "ph-val", if = "target.distance") {
        right = "{{= 7.5*vars.s}}"; y = "{{= 7.2*vars.s}}"; width = "{{= 32*vars.s}}"; height = "{{= 6.5*vars.s}}"
        fontSize = "{{= 6.2*vars.s}}"; textAlign = right; color = "{{= vars.d_muted}}"
      }
      repeat (source = "targetEquipment", as = "gear", key = "{{gear.slot}}") { position = absolute; layout = absolute; width = 100%; height = 100%
        item (source = "gear", if = "{{= gear.count>0}}") { position = absolute; right = "{{= (7+index*9.5)*vars.s}}"; y = "{{= 18.5*vars.s}}"; width = "{{= 8.5*vars.s}}"; height = "{{= 8.5*vars.s}}" }
      }
      rect { position = absolute; x = "{{= 7*vars.s}}"; bottom = "{{= 6.5*vars.s}}"; width = "{{= (vars.w-14)*vars.s}}"; height = "{{= 3.6*vars.s}}"; radius = "{{= 1.8*vars.s}}"; fill = "{{= vars.h_bg}}"; stroke = "{{= vars.d_hairline}}"; strokeWidth = "{{= .45*vars.s}}" }
      rect {
        position = absolute; x = "{{= 7*vars.s}}"; bottom = "{{= 6.5*vars.s}}"
        width = "{{= (vars.w-14)*clamp(r.fraction,0,1)*vars.s}}"; height = "{{= 3.6*vars.s}}"; radius = "{{= 1.8*vars.s}}"
        fillTopLeft = "{{= r.fraction<.25 ? vars.d_danger : (vars.is_light ? '#16A34A' : '#4EC98F')}}"
        fillBottomLeft = "{{= r.fraction<.25 ? vars.d_danger : (vars.is_light ? '#16A34A' : '#4EC98F')}}"
        fillTopRight = "{{= r.fraction<.25 ? vars.d_danger : (vars.is_light ? '#22C55E' : '#7EE0AE')}}"
        fillBottomRight = "{{= r.fraction<.25 ? vars.d_danger : (vars.is_light ? '#22C55E' : '#7EE0AE')}}"
        transitionDuration = 220ms; easing = "spring-gentle"; animateLayout = true
      }
      rect (if = "{{= target.absorption && r.absorption>0}}") {
        position = absolute
        x = "{{= (7 + (vars.w-14)*clamp(r.fraction,0,1) + 1.5)*vars.s}}"; bottom = "{{= 6.5*vars.s}}"
        width = "{{= max(0, min((vars.w-14)*clamp(r.absorptionFraction,0,1), (vars.w-14)*(1-clamp(r.fraction,0,1))-1.5))*vars.s}}"; height = "{{= 3.6*vars.s}}"; radius = "{{= 1.8*vars.s}}"; fill = "{{= vars.d_warn}}"
      }
    }
  }
  div (id = "target-native", if = "{{= target.style=='zakohp' && (hudEditing || (target.enabled && targetVisible && targetData.player))}}") {
    let hp = "(targetVisible && targetData.player) ? targetData.health : (hudEditing ? 20 : 0)"
    position = absolute; layout = absolute; hudScale = "{{target.scale}}"
    x = "{{= width/2+target.offsetX-max(6,len(format(vars.hp,'integer'))*6)*target.scale*(vars.hp<10 ? 2 : 1)/2}}"
    y = "{{= floor(height/(target.scale*(vars.hp<10 ? 2 : 1)*2))*target.scale*(vars.hp<10 ? 2 : 1)+4*target.scale*(vars.hp<10 ? 2 : 1)+target.offsetY-64}}"
    width = "{{= max(6,len(format(vars.hp,'integer'))*6)*target.scale*(vars.hp<10 ? 2 : 1)}}"; height = "{{= 9*target.scale*(vars.hp<10 ? 2 : 1)}}"
    game-text "{{= format(vars.hp,'integer')}}" { position = absolute; x = 50%; anchorX = .5; width = 100%; height = 100%; textAlign = pixel-center; pixelOriginX = "{{target.offsetX}}"; size = "{{= target.scale*(vars.hp<10 ? 2 : 1)}}"; shadow = 1; color = "{{= vars.hp<6 ? '#FCA5A5' : vars.hp<12 ? '#FDE68A' : '#55FF55'}}" }
  }
}

component "hud.inventory" {
  panel (id = "inventory-frame", style = "ph-frame", if = "{{= hudEditing || inventory.enabled}}") {
    let cell = "max(15,(max(152,inventory.width)-8-16)/9)"
    let gap = "2"
    let w = "8+9*vars.cell+8*vars.gap"
    let totalRows = "inventory.rows+(inventory.hotbar ? 1 : 0)"
    let h = "8+vars.totalRows*vars.cell+max(0,vars.totalRows-1)*vars.gap+(inventory.hotbar ? 4 : 0)"
    let o = "inventory.opacity*vars.h_glass_o"
    let edge = "inventory.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(inventory.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "inventory.layoutOrder==0 && inventory.scale==1 && inventory.anchorX==1 && inventory.anchorY==1 && inventory.offsetX==-20 && inventory.offsetY==-54"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? width-vars.w*vars.s-10 : inventory.anchorX*(width-vars.w*vars.s)+inventory.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? height-vars.h*vars.s-48 : inventory.anchorY*(height-vars.h*vars.s)+inventory.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"

    rect (if = "inventory.hotbar") { position = absolute; x = "{{= 5*vars.s}}"; y = "{{= (4+inventory.rows*(vars.cell+vars.gap)+.7)*vars.s}}"; width = "{{= (vars.w-10)*vars.s}}"; height = "{{= .6*vars.s}}"; fill = "{{= vars.d_hairline}}" }
    repeat (source = "inventoryCells", as = "r", key = "{{r.slotId}}") {
      position = absolute; layout = absolute; width = 100%; height = 100%
      div {
        let is = "min(14,vars.cell-2.5)"
        position = absolute; layout = absolute
        x = "{{= (4+r.column*(vars.cell+vars.gap))*vars.s}}"
        y = "{{= (4+r.row*(vars.cell+vars.gap)+(r.hotbar ? 4 : 0))*vars.s}}"
        width = "{{= vars.cell*vars.s}}"; height = "{{= vars.cell*vars.s}}"
        rect { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; radius = "{{= min(vars.r_sm,3.5)*vars.s}}"; fill = "{{= vars.is_light ? '#FFFFFF8A' : vars.h_bg}}"; stroke = "{{= vars.d_hairline}}"; strokeWidth = "{{= .4*vars.s}}" }
        item (source = "r.slot", if = "r.occupied") { position = absolute; x = "{{= (vars.cell-vars.is)/2*vars.s}}"; y = "{{= (vars.cell-vars.is)/2*vars.s}}"; width = "{{= vars.is*vars.s}}"; height = "{{= vars.is*vars.s}}" }
        text "{{r.count|integer}}" (style = "ph-val", if = "{{= inventory.counts && r.stacked}}") { right = "{{= 1.5*vars.s}}"; bottom = "{{= 1.8*vars.s}}"; width = "{{= (vars.cell-2)*vars.s}}"; height = "{{= 5.6*vars.s}}"; fontSize = "{{= 5.3*vars.s}}"; textAlign = right }
        rect (if = "{{= inventory.durability && r.damageable}}") { position = absolute; x = "{{= 2.5*vars.s}}"; bottom = "{{= 1.5*vars.s}}"; width = "{{= max(0,(vars.cell-5)*r.fraction)*vars.s}}"; height = "{{= 1.1*vars.s}}"; radius = "{{= .5*vars.s}}"; fill = "{{= r.fraction>.25 ? vars.d_accent : vars.d_danger}}" }
      }
    }
  }
}

component "hud.armor" {
  panel (id = "armor-frame", style = "ph-frame", if = "{{= hudEditing || armor.enabled}}") {
    let durMode = "!armor.durability ? 'off' : (armor.durabilityStyle=='auto' ? (armor.style=='minecraft' ? 'vanilla' : 'bar') : armor.durabilityStyle)"
    let showVanillaBar = "vars.durMode=='vanilla'"
    let aboveH = "armor.horizontal && (vars.durMode=='bar' || vars.durMode=='text') && armor.durabilityPosition=='above'"
    let refCells = "vars.aboveH && armor.style=='visual' && !armor.names && armor.durabilityStyle=='auto'"
    let showBar = "vars.durMode=='bar' && !vars.refCells"
    let showNum = "vars.durMode=='bar' || vars.durMode=='text'"
    let w = "armor.horizontal ? (armor.style=='minecraft' ? 82 : (armor.names ? max(168,armor.width) : (armor.width==128 ? (vars.refCells ? 98 : 96) : max(92,armor.width)))) : (armor.names ? max(112,armor.width) : vars.showNum ? (armor.width==128 ? 58 : max(54,armor.width*.52)) : 24)"
    let itemTop = "vars.aboveH ? (vars.refCells ? 9.5 : (vars.showBar ? 12.5 : 9)) : 0"
    let row = "armor.horizontal ? (armor.names && vars.showBar ? 28 : 22) + vars.itemTop : (armor.names && vars.showBar ? 26 : (vars.showBar && armor.style=='visual') ? 24 : 22)"
    let vPad = "(!armor.horizontal && armor.style=='visual') ? 3 : 0"
    let vGap = "(!armor.horizontal && armor.style=='minecraft') ? 2 : 0"
    let h = "armor.horizontal ? (armor.names ? ((vars.showBar || vars.aboveH) ? 43 : vars.showNum ? 37 : 30) : vars.refCells ? 33 : (vars.aboveH && vars.showBar) ? 35 : (vars.showBar || vars.aboveH) ? 31 : vars.showNum ? 29 : 22) : (vars.vPad*2 + 4*vars.row + 3*vars.vGap)"
    let o = "armor.opacity*vars.h_glass_o"
    let s = "max(.01,min(armor.scale,width/vars.w,height/vars.h))"
    let automatic = "armor.layoutOrder==0 && armor.scale==1 && armor.horizontal && armor.anchorX==0 && armor.anchorY==1 && armor.offsetX==20 && armor.offsetY==-56"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? floor((width-182)/2)+190+(leftMainArm ? 28 : 0) : armor.anchorX*(width-vars.w*vars.s)+armor.offsetX,0,max(0,width-vars.w*vars.s))}}"
    y = "{{= clamp(vars.automatic ? height-vars.h*vars.s-8 : armor.anchorY*(height-vars.h*vars.s)+armor.offsetY,0,max(0,height-vars.h*vars.s))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= armor.style=='visual' ? vars.h_surface : '#00000000'}}"
    borderWidth = "{{= armor.style=='visual' ? .65*vars.s : 0}}"

    repeat (source = "armorSlots", as = "r", key = "{{r.slotId}}") {
      position = absolute; layout = absolute; width = 100%; height = 100%
      div {
        let mcH = "armor.horizontal && armor.style=='minecraft'"
        let slotLeft = "(!vars.mcH || index==0) ? 3 : 2"
        let slotRight = "(!vars.mcH || index==3) ? 3 : 2"
        let colIdx = "vars.refCells ? (3-index) : index"
        let cw = "armor.horizontal ? (armor.style=='minecraft' ? (index==0 || index==3 ? 21 : 20) : (vars.w-8)/4) : vars.w"
        let cellX = "armor.horizontal ? (armor.style=='minecraft' ? (index==0 ? 0 : 1+index*20) : 4+vars.colIdx*vars.cw) : 0"
        let rh = "armor.horizontal ? vars.h : vars.row"
        let durCol = "r.fraction>=.65 ? vars.d_pos : r.fraction>=.30 ? vars.d_warn : vars.d_danger"
        let vanillaBarCol = "r.fraction>=.5 ? lerpColor('#FFFF00','#00FF00',(r.fraction-.5)*2) : lerpColor('#FF0000','#FFFF00',r.fraction*2)"
        let slotY = "armor.horizontal ? vars.itemTop : (vars.rh-22)/2"
        let itemX = "armor.horizontal ? (armor.style=='minecraft' ? vars.slotLeft : (vars.cw-16)/2) : 4"
        let itemY = "armor.horizontal ? (vars.itemTop+3) : (vars.rh-16)/2"
        let vAbove = "!armor.horizontal && armor.durabilityPosition=='above'"
        let numY = "armor.horizontal ? (vars.aboveH ? 2.5 : 20) : (armor.names ? (vars.showBar ? (vars.vAbove ? 8.5 : 12) : (vars.vAbove ? 4.5 : 12.5)) : (vars.showBar ? (vars.vAbove ? (vars.rh-11)/2+4 : (vars.rh-11)/2) : (vars.rh-6)/2))"
        let nameY = "armor.horizontal ? (vars.aboveH ? 35 : (vars.showBar ? 31 : vars.showNum ? 29 : 21)) : (vars.showBar ? (vars.vAbove ? 16.5 : 4) : vars.showNum ? (vars.vAbove ? 12.5 : 4.5) : (vars.rh-6)/2)"
        let barY = "armor.horizontal ? (vars.aboveH ? 10.8 : 27.5) : (armor.names ? (vars.vAbove ? 4.5 : 20) : (vars.vAbove ? (vars.rh-11)/2 : (vars.rh-11)/2+8.5))"
        position = absolute; layout = absolute; x = "{{= vars.cellX*vars.s}}"; y = "{{= (armor.horizontal ? 0 : vars.vPad+index*(vars.rh+vars.vGap))*vars.s}}"; width = "{{= vars.cw*vars.s}}"; height = "{{= vars.rh*vars.s}}"
        rect (if = "{{= armor.style=='visual' && !armor.horizontal && index>0}}") { position = absolute; x = "{{= 4*vars.s}}"; y = 0px; width = "{{= max(0,vars.cw-8)*vars.s}}"; height = "{{= .5*vars.s}}"; fill = "{{= vars.d_hairline}}" }
        rect (if = "{{= vars.refCells}}") {
          position = absolute; x = "{{= ((vars.cw-18)/2)*vars.s}}"; y = "{{= (vars.itemY-1)*vars.s}}"; width = "{{= 18*vars.s}}"; height = "{{= 18*vars.s}}"
          radius = "{{= min(vars.r_sm,4.2)*vars.s}}"
          fill = "{{= r.occupied ? alphaColor(vars.durCol,.16) : vars.h_bg}}"
          stroke = "{{= r.occupied ? alphaColor(vars.durCol,.42) : vars.d_hairline}}"; strokeWidth = "{{= .6*vars.s}}"
        }
        div (if = "armor.style=minecraft") { position = absolute; layout = absolute; x = "{{= (armor.horizontal ? 0 : 1)*vars.s}}"; y = "{{= vars.slotY*vars.s}}"; width = "{{= (vars.slotLeft+16+vars.slotRight)*vars.s}}"; height = "{{= 22*vars.s}}"
          sprite (if = "{{= !vars.mcH || index==0}}", src = "minecraft:hud/hotbar", u = "0", v = "0", region-width = "3", region-height = "22", source-width = "182", source-height = "22") { position = absolute; x = 0px; y = 0px; width = "{{= 3*vars.s}}"; height = 100%; color = #FFFFFF }
          sprite (if = "{{= vars.mcH && index>0}}", src = "minecraft:hud/hotbar", u = "21", v = "0", region-width = "2", region-height = "22", source-width = "182", source-height = "22") { position = absolute; x = 0px; y = 0px; width = "{{= 2*vars.s}}"; height = 100%; color = #FFFFFF }
          sprite (src = "minecraft:hud/hotbar", u = "3", v = "0", region-width = "16", region-height = "3", source-width = "182", source-height = "22") { position = absolute; x = "{{= vars.slotLeft*vars.s}}"; y = 0px; width = "{{= 16*vars.s}}"; height = "{{= 3*vars.s}}"; color = #FFFFFF }
          sprite (src = "minecraft:hud/hotbar", u = "3", v = "3", region-width = "16", region-height = "16", source-width = "182", source-height = "22") { position = absolute; x = "{{= vars.slotLeft*vars.s}}"; y = "{{= 3*vars.s}}"; width = "{{= 16*vars.s}}"; height = "{{= 16*vars.s}}"; color = "{{= alphaColor('#FFFFFF',armor.opacity*theme.backgroundOpacity)}}" }
          sprite (src = "minecraft:hud/hotbar", u = "3", v = "19", region-width = "16", region-height = "3", source-width = "182", source-height = "22") { position = absolute; x = "{{= vars.slotLeft*vars.s}}"; y = "{{= 19*vars.s}}"; width = "{{= 16*vars.s}}"; height = "{{= 3*vars.s}}"; color = #FFFFFF }
          sprite (if = "{{= vars.mcH && index<3}}", src = "minecraft:hud/hotbar", u = "19", v = "0", region-width = "2", region-height = "22", source-width = "182", source-height = "22") { position = absolute; x = "{{= (vars.slotLeft+16)*vars.s}}"; y = 0px; width = "{{= 2*vars.s}}"; height = 100%; color = #FFFFFF }
          sprite (if = "{{= !vars.mcH || index==3}}", src = "minecraft:hud/hotbar", u = "179", v = "0", region-width = "3", region-height = "22", source-width = "182", source-height = "22") { position = absolute; x = "{{= (vars.slotLeft+16)*vars.s}}"; y = 0px; width = "{{= 3*vars.s}}"; height = 100%; color = #FFFFFF }
        }
        item (source = "r.slot", if = "r.occupied") { position = absolute; x = "{{= vars.itemX*vars.s}}"; y = "{{= vars.itemY*vars.s}}"; width = "{{= 16*vars.s}}"; height = "{{= 16*vars.s}}" }
        rect (if = "{{= vars.showVanillaBar && r.occupied && r.damageable && (r.fraction<1 || hudEditing)}}") { position = absolute; x = "{{= (vars.itemX+2)*vars.s}}"; y = "{{= (vars.itemY+13)*vars.s}}"; width = "{{= 13*vars.s}}"; height = "{{= 2*vars.s}}"; radius = 0px; fill = #000000FF }
        rect (if = "{{= vars.showVanillaBar && r.occupied && r.damageable && (r.fraction<1 || hudEditing)}}") { position = absolute; x = "{{= (vars.itemX+2)*vars.s}}"; y = "{{= (vars.itemY+13)*vars.s}}"; width = "{{= clamp(floor(13*r.fraction+.5),0,13)*vars.s}}"; height = "{{= 1*vars.s}}"; radius = 0px; fill = "{{= vars.vanillaBarCol}}" }
        text "{{= armor.percent ? format(r.remainingPercent,'integer')+'%' : format(r.remainingDurability,'integer')}}" (style = "ph-small", if = "{{= vars.showNum && r.occupied && r.damageable}}") {
          textMotion = numeric; x = "{{= (armor.horizontal ? 1 : 25)*vars.s}}"; y = "{{= vars.numY*vars.s}}"
          width = "{{= (armor.horizontal ? vars.cw-2 : max(0,vars.w-29))*vars.s}}"; height = "{{= 6*vars.s}}"; fontSize = "{{= (armor.horizontal ? (vars.refCells ? 5.6 : 5.3) : 5.6)*vars.s}}"
          fontFamily = geist-mono
          textAlign = "{{= armor.horizontal ? 'center' : 'right'}}"; color = "{{= vars.durCol}}"
        }
        text "{{r.name}}" (style = "ph-small", if = "{{= armor.names && r.occupied}}", format = "minecraft") { x = "{{= (armor.horizontal ? 2 : 25)*vars.s}}"; y = "{{= vars.nameY*vars.s}}"; width = "{{= (armor.horizontal ? vars.cw-4 : max(0,vars.w-29))*vars.s}}"; height = "{{= 6*vars.s}}"; textAlign = "{{= armor.horizontal ? 'center' : 'left'}}" }
        rect (if = "{{= vars.showBar && r.occupied && r.damageable}}") { position = absolute; x = "{{= (armor.horizontal ? 3 : 25)*vars.s}}"; y = "{{= vars.barY*vars.s}}"; width = "{{= (armor.horizontal ? vars.cw-6 : max(0,vars.w-29))*vars.s}}"; height = "{{= 1*vars.s}}"; radius = "{{= .5*vars.s}}"; fill = "{{= vars.h_bg}}" }
        rect (if = "{{= vars.showBar && r.occupied && r.damageable}}") { position = absolute; x = "{{= (armor.horizontal ? 3 : 25)*vars.s}}"; y = "{{= vars.barY*vars.s}}"; width = "{{= max(0,(armor.horizontal ? vars.cw-6 : max(0,vars.w-29))*r.fraction)*vars.s}}"; height = "{{= 1*vars.s}}"; radius = "{{= .5*vars.s}}"; fill = "{{= vars.durCol}}" }
      }
    }
  }
}

component "hud.scoreboard" {
  panel (id = "scoreboard-frame", style = "ph-frame", if = "{{= hudEditing || (scoreboard.enabled && scoreboardData.active)}}") {
    let titletext = "len(scoreboardData.title)>0 ? scoreboardData.title : (hudEditing ? i18n.module.scoreboard.label : '')"
    let visualfont = "scoreboard.font=='visual'"
    let sw = "!scoreboard.hideScores ? max(16,ceil(vars.visualfont ? maxRowTextWidth('scoreboardData.lines','score','',6.4,'geist-mono',false,0) : maxRowGameTextWidth('scoreboardData.lines','','score',1))) : 0"
    let titlew = "vars.visualfont ? textWidth(format(vars.titletext,'plain'),7.5,'studio-sans-medium',true,0) : gameTextWidth(vars.titletext,1)"
    let rowsw = "vars.visualfont ? maxRowTextWidth('scoreboardData.lines','text|plain','',7,'studio-sans',false,0)+(!scoreboard.hideScores ? vars.sw : 0) : maxRowGameTextWidth('scoreboardData.lines','text',!scoreboard.hideScores ? 'score' : '',1)"
    let contentw = "max(vars.titlew,vars.rowsw+(!scoreboard.hideScores ? 12 : 0))+18"
    let w = "min(320,max(146,scoreboard.width,ceil(vars.contentw)))"
    let h = "27+max(1,retainedCount('scoreboardData.lines'))*12+6"
    let o = "scoreboard.opacity*vars.h_glass_o"
    let edge = "scoreboard.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(scoreboard.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "scoreboard.layoutOrder==0 && scoreboard.scale==1 && scoreboard.anchorX==1 && scoreboard.anchorY==.5 && scoreboard.offsetX==-10 && scoreboard.offsetY==0"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? width-vars.w*vars.s-10 : scoreboard.anchorX*(width-vars.w*vars.s)+scoreboard.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? 38+((hudEditing || (hud.enabled && (!hud.hideWhenEmpty || retainedCount('cooldownRows')>0))) ? vars.ph_cd_h*vars.ph_cd_s+8 : 0) : scoreboard.anchorY*(height-vars.h*vars.s)+scoreboard.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= scoreboard.background ? vars.h_surface : '#00000000'}}"
    borderWidth = "{{= scoreboard.background ? .65*vars.s : 0}}"
    borderColor = "{{= (vars.is_light ? '#0F172A20' : '#FFFFFF1C')}}"

    game-text "{{= vars.titletext}}" (if = "{{= !vars.visualfont}}") { overflow = hidden; position = absolute; padding = 0px; textAlign = center; x = "{{= 8*vars.s}}"; y = "{{= 6.5*vars.s}}"; width = "{{= (vars.w-16)*vars.s}}"; height = "{{= 10*vars.s}}"; size = "{{= vars.s}}"; shadow = "{{= vars.is_light ? 0 : 1}}"; color = "{{= vars.d_text}}" }
    text "{{= vars.titletext}}" (if = "{{= vars.visualfont}}", format = "minecraft") { position = absolute; padding = 0px; textAlign = center; fontFamily = studio-sans-medium; fontWeight = bold; fontSize = "{{= 7.5*vars.s}}"; textOverflow = ellipsis; x = "{{= 8*vars.s}}"; y = 0px; width = "{{= (vars.w-16)*vars.s}}"; height = "{{= 22*vars.s}}"; color = "{{= vars.d_text}}" }
    rect (if = "scoreboard.background") { position = absolute; x = 0px; y = "{{= 22*vars.s}}"; width = 100%; height = "{{= .65*vars.s}}"; fill = "{{= vars.d_hairline}}" }

    repeat (source = "scoreboardData.lines", as = "r", key = "{{r.id}}") {
      position = absolute; layout = absolute; width = 100%; height = 100%
      game-text "{{r.text}}" (if = "{{= !vars.visualfont}}") { overflow = hidden; position = absolute; padding = 0px; x = "{{= 8*vars.s}}"; y = "{{= (27+index*12)*vars.s}}"; width = "{{= (vars.w-16-(!scoreboard.hideScores ? vars.sw+8 : 0))*vars.s}}"; height = "{{= 10*vars.s}}"; size = "{{= vars.s}}"; shadow = "{{= vars.is_light ? 0 : 1}}"; color = "{{= vars.d_text}}" }
      game-text "{{r.score}}" (if = "{{= !vars.visualfont && !scoreboard.hideScores}}") { overflow = hidden; position = absolute; padding = 0px; textAlign = right; right = "{{= 8*vars.s}}"; y = "{{= (27+index*12)*vars.s}}"; width = "{{= vars.sw*vars.s}}"; height = "{{= 10*vars.s}}"; size = "{{= vars.s}}"; shadow = "{{= vars.is_light ? 0 : 1}}"; color = "{{= vars.d_danger}}" }
      text "{{r.text}}" (if = "{{= vars.visualfont}}", format = "minecraft") { position = absolute; padding = 0px; fontSize = "{{= 7*vars.s}}"; textOverflow = ellipsis; x = "{{= 8*vars.s}}"; y = "{{= (27+index*12)*vars.s}}"; width = "{{= (vars.w-16-(!scoreboard.hideScores ? vars.sw+8 : 0))*vars.s}}"; height = "{{= 10*vars.s}}"; color = "{{= vars.d_text}}" }
      text "{{r.score}}" (if = "{{= vars.visualfont && !scoreboard.hideScores}}") { position = absolute; padding = 0px; fontFamily = geist-mono; fontSize = "{{= 6.3*vars.s}}"; textOverflow = ellipsis; textAlign = right; right = "{{= 8*vars.s}}"; y = "{{= (27+index*12)*vars.s}}"; width = "{{= vars.sw*vars.s}}"; height = "{{= 10*vars.s}}"; color = "{{= vars.d_danger}}" }
    }
  }
}

component "hud.keystrokes" {
  panel (id = "keystrokes-frame", style = "ph-frame", if = "{{= hudEditing || keystrokes.enabled}}") {
    let w = "82"; let h = "keystrokes.space ? (keystrokes.mouseButtons ? 93 : 71) : (keystrokes.mouseButtons ? 80 : 56)"
    let o = "keystrokes.opacity*vars.h_glass_o"
    let edge = "keystrokes.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(keystrokes.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "keystrokes.layoutOrder==0 && keystrokes.scale==1 && keystrokes.anchorX==0 && keystrokes.anchorY==0 && keystrokes.offsetX==20 && keystrokes.offsetY==20"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? (hudEditing ? 258 : 10) : keystrokes.anchorX*(width-vars.w*vars.s)+keystrokes.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? (hudEditing ? height-vars.h*vars.s-10 : height-vars.h*vars.s-36) : keystrokes.anchorY*(height-vars.h*vars.s)+keystrokes.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= keystrokes.background ? vars.h_surface : '#00000000'}}"; borderWidth = "{{= keystrokes.background ? .65*vars.s : 0}}"

    panel { position = absolute; x = "{{= 30.75*vars.s}}"; y = "{{= 6.25*vars.s}}"; width = "{{= 20.5*vars.s}}"; height = "{{= 20.5*vars.s}}"; borderRadius = "{{= vars.r_sm*vars.s}}"; background = "{{= keystrokesData.w ? vars.d_accent : vars.h_raised}}"; borderWidth = "{{= .55*vars.s}}"; borderColor = "{{= keystrokesData.w ? vars.d_accent : vars.t_off_border}}"
      text "W" (style = "ph-val") { x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= 7.6*vars.s}}"; textAlign = center; color = "{{= keystrokesData.w ? vars.d_on_accent : vars.d_text}}" }
    }
    panel { position = absolute; x = "{{= 7.75*vars.s}}"; y = "{{= 29.25*vars.s}}"; width = "{{= 20.5*vars.s}}"; height = "{{= 20.5*vars.s}}"; borderRadius = "{{= vars.r_sm*vars.s}}"; background = "{{= keystrokesData.a ? vars.d_accent : vars.h_raised}}"; borderWidth = "{{= .55*vars.s}}"; borderColor = "{{= keystrokesData.a ? vars.d_accent : vars.t_off_border}}"
      text "A" (style = "ph-val") { x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= 7.6*vars.s}}"; textAlign = center; color = "{{= keystrokesData.a ? vars.d_on_accent : vars.d_text}}" }
    }
    panel { position = absolute; x = "{{= 30.75*vars.s}}"; y = "{{= 29.25*vars.s}}"; width = "{{= 20.5*vars.s}}"; height = "{{= 20.5*vars.s}}"; borderRadius = "{{= vars.r_sm*vars.s}}"; background = "{{= keystrokesData.s ? vars.d_accent : vars.h_raised}}"; borderWidth = "{{= .55*vars.s}}"; borderColor = "{{= keystrokesData.s ? vars.d_accent : vars.t_off_border}}"
      text "S" (style = "ph-val") { x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= 7.6*vars.s}}"; textAlign = center; color = "{{= keystrokesData.s ? vars.d_on_accent : vars.d_text}}" }
    }
    panel { position = absolute; x = "{{= 53.75*vars.s}}"; y = "{{= 29.25*vars.s}}"; width = "{{= 20.5*vars.s}}"; height = "{{= 20.5*vars.s}}"; borderRadius = "{{= vars.r_sm*vars.s}}"; background = "{{= keystrokesData.d ? vars.d_accent : vars.h_raised}}"; borderWidth = "{{= .55*vars.s}}"; borderColor = "{{= keystrokesData.d ? vars.d_accent : vars.t_off_border}}"
      text "D" (style = "ph-val") { x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= 7.6*vars.s}}"; textAlign = center; color = "{{= keystrokesData.d ? vars.d_on_accent : vars.d_text}}" }
    }
    panel (if = "keystrokes.mouseButtons") { position = absolute; x = "{{= 7.75*vars.s}}"; y = "{{= 55*vars.s}}"; width = "{{= 30.5*vars.s}}"; height = "{{= 20*vars.s}}"; borderRadius = "{{= vars.r_sm*vars.s}}"; background = "{{= keystrokesData.lmb ? vars.d_accent : vars.h_raised}}"; borderWidth = "{{= .55*vars.s}}"; borderColor = "{{= keystrokesData.lmb ? vars.d_accent : vars.t_off_border}}"
      text "{{i18n.hud.keystrokes.lmb}}" (style = "ph-small") { x = 0px; y = "{{= (keystrokes.cps ? 2.2 : 0)*vars.s}}"; width = 100%; height = "{{= (keystrokes.cps ? 7.2 : 20)*vars.s}}"; fontSize = "{{= 6.3*vars.s}}"; textAlign = center; color = "{{= keystrokesData.lmb ? vars.d_on_accent : vars.d_text}}" }
      text "{{= hudEditing ? keystrokesData.lmbText : format(keystrokesData.lmbCps,'integer')}}" (style = "ph-small", if = "keystrokes.cps") { textMotion = numeric; fontFamily = studio-sans-medium; x = 0px; y = "{{= 10.6*vars.s}}"; width = 100%; height = "{{= 7.2*vars.s}}"; fontSize = "{{= 5.8*vars.s}}"; textAlign = center; color = "{{= keystrokesData.lmb ? vars.d_on_accent : vars.d_muted}}" }
    }
    panel (if = "keystrokes.mouseButtons") { position = absolute; x = "{{= 43.75*vars.s}}"; y = "{{= 55*vars.s}}"; width = "{{= 30.5*vars.s}}"; height = "{{= 20*vars.s}}"; borderRadius = "{{= vars.r_sm*vars.s}}"; background = "{{= keystrokesData.rmb ? vars.d_accent : vars.h_raised}}"; borderWidth = "{{= .55*vars.s}}"; borderColor = "{{= keystrokesData.rmb ? vars.d_accent : vars.t_off_border}}"
      text "{{i18n.hud.keystrokes.rmb}}" (style = "ph-small") { x = 0px; y = "{{= (keystrokes.cps ? 2.2 : 0)*vars.s}}"; width = 100%; height = "{{= (keystrokes.cps ? 7.2 : 20)*vars.s}}"; fontSize = "{{= 6.3*vars.s}}"; textAlign = center; color = "{{= keystrokesData.rmb ? vars.d_on_accent : vars.d_text}}" }
      text "{{= hudEditing ? keystrokesData.rmbText : format(keystrokesData.rmbCps,'integer')}}" (style = "ph-small", if = "keystrokes.cps") { textMotion = numeric; fontFamily = studio-sans-medium; x = 0px; y = "{{= 10.6*vars.s}}"; width = 100%; height = "{{= 7.2*vars.s}}"; fontSize = "{{= 5.8*vars.s}}"; textAlign = center; color = "{{= keystrokesData.rmb ? vars.d_on_accent : vars.d_muted}}" }
    }
    panel (if = "keystrokes.space") { position = absolute; x = "{{= 7.75*vars.s}}"; y = "{{= (keystrokes.mouseButtons ? 77.5 : 55.5)*vars.s}}"; width = "{{= 66.5*vars.s}}"; height = "{{= 10*vars.s}}"; borderRadius = "{{= vars.r_sm*vars.s}}"; background = "{{= keystrokesData.space ? vars.d_accent : vars.h_raised}}"; borderWidth = "{{= .55*vars.s}}"; borderColor = "{{= keystrokesData.space ? vars.d_accent : vars.t_off_border}}"
      rect { position = absolute; x = "{{= 19.25*vars.s}}"; y = "{{= 4.4*vars.s}}"; width = "{{= 28*vars.s}}"; height = "{{= 1.2*vars.s}}"; radius = "{{= .6*vars.s}}"; fill = "{{= keystrokesData.space ? vars.d_on_accent : vars.d_muted}}" }
    }
  }
}

component "hud.coordinates" {
  panel (id = "coordinates-frame", style = "ph-frame", if = "{{= hudEditing || coordinates.enabled}}") {
    let w = "min(220,max(62,textWidth(coordinatesData.xyz,6.8,'geist-mono')+29))"; let h = "20"; let o = "coordinates.opacity*vars.h_glass_o"
    let edge = "coordinates.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(coordinates.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "coordinates.layoutOrder==0 && coordinates.scale==1 && coordinates.anchorX==0 && coordinates.anchorY==1 && coordinates.offsetX==10 && coordinates.offsetY==-10"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(coordinates.anchorX*(width-vars.w*vars.s)+coordinates.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(coordinates.anchorY*(height-vars.h*vars.s)+coordinates.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= coordinates.background ? vars.h_surface : '#00000000'}}"
    borderWidth = "{{= coordinates.background ? .65*vars.s : 0}}"
    borderColor = "{{= (vars.is_light ? '#0F172A20' : '#FFFFFF1C')}}"
    icon (src = "coordinates") { position = absolute; x = "{{= 7.5*vars.s}}"; y = "{{= 5.25*vars.s}}"; width = "{{= 9.5*vars.s}}"; height = "{{= 9.5*vars.s}}"; color = "{{= vars.d_muted}}" }
    text "{{coordinatesData.xyz}}" (style = "ph-val") { x = "{{= 20.5*vars.s}}"; y = 0px; width = "{{= (vars.w-27)*vars.s}}"; height = 100%; fontSize = "{{= 6.8*vars.s}}" }
  }
}

component "hud.ping" {
  panel (id = "ping-frame", style = "ph-frame", if = "{{= hudEditing || ping.enabled}}") {
    let w = "vars.ph_ping_w"; let h = "20"; let o = "ping.opacity*vars.h_glass_o"
    let edge = "ping.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(ping.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "ping.layoutOrder==0 && ping.scale==1 && ping.anchorX==1 && ping.anchorY==0 && ping.offsetX==-10 && ping.offsetY==10"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(ping.anchorX*(width-vars.w*vars.s)+ping.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(ping.anchorY*(height-vars.h*vars.s)+ping.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= ping.background ? vars.h_surface : '#00000000'}}"
    borderWidth = "{{= ping.background ? .65*vars.s : 0}}"
    borderColor = "{{= (vars.is_light ? '#0F172A20' : '#FFFFFF1C')}}"
    icon (src = "ping") { position = absolute; x = "{{= 7.5*vars.s}}"; y = "{{= 5.25*vars.s}}"; width = "{{= 9.5*vars.s}}"; height = "{{= 9.5*vars.s}}"; color = "{{= ping.colored ? pingData.pingColor : vars.d_muted}}" }
    text "{{pingData.pingText}}" (style = "ph-val") { x = "{{= 20.5*vars.s}}"; y = 0px; width = "{{= (vars.w-26)*vars.s}}"; height = 100%; fontSize = "{{= 6.8*vars.s}}" }
  }
}

component "hud.fps" {
  panel (id = "fps-frame", style = "ph-frame", if = "{{= hudEditing || fps.enabled}}") {
    let w = "vars.ph_fps_w"; let h = "20"; let o = "fps.opacity*vars.h_glass_o"
    let edge = "fps.layoutOrder>0 ? 0 : 8"
    let s = "max(.01,min(fps.scale*menu.hudScale*(vars.automatic ? vars.ph_fit : 1),(width-vars.edge*2)/vars.w,(height-vars.edge*2)/vars.h))"
    let automatic = "fps.layoutOrder==0 && fps.scale==1 && fps.anchorX==1 && fps.anchorY==0 && fps.offsetX==-10 && fps.offsetY==36"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(vars.automatic ? width-10-vars.ph_ping_w*vars.s-6-vars.w*vars.s : fps.anchorX*(width-vars.w*vars.s)+fps.offsetX,vars.edge,max(vars.edge,width-vars.w*vars.s-vars.edge))}}"
    y = "{{= clamp(vars.automatic ? 10 : fps.anchorY*(height-vars.h*vars.s)+fps.offsetY,vars.edge,max(vars.edge,height-vars.h*vars.s-vars.edge))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= fps.background ? vars.h_surface : '#00000000'}}"
    borderWidth = "{{= fps.background ? .65*vars.s : 0}}"
    borderColor = "{{= (vars.is_light ? '#0F172A20' : '#FFFFFF1C')}}"
    icon (src = "fps") { position = absolute; x = "{{= 7.5*vars.s}}"; y = "{{= 5.25*vars.s}}"; width = "{{= 9.5*vars.s}}"; height = "{{= 9.5*vars.s}}"; color = "{{= fps.colored ? fpsData.color : vars.d_muted}}" }
    text "{{fpsData.text}}" (style = "ph-val") { x = "{{= 20.5*vars.s}}"; y = 0px; width = "{{= (vars.w-26)*vars.s}}"; height = 100%; fontSize = "{{= 6.8*vars.s}}" }
  }
}

component "hud.betterChat" {
  panel (id = "betterChat-frame", style = "ph-frame", if = "hudEditing") {
    let w = "240"; let h = "96"; let o = "max(.25,betterChat.backgroundOpacity)*vars.h_glass_o"
    let s = "max(.01,min(betterChat.scale,width/vars.w,height/vars.h))"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(betterChat.anchorX*(width-vars.w*vars.s)+betterChat.offsetX,0,max(0,width-vars.w*vars.s))}}"
    y = "{{= clamp(betterChat.anchorY*(height-vars.h*vars.s)+betterChat.offsetY,0,max(0,height-vars.h*vars.s))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"; borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= betterChat.backgroundStyle=='transparent' ? '#00000000' : vars.h_surface}}"
    borderWidth = "{{= .65*vars.s}}"
    icon (src = "better-chat") { position = absolute; x = "{{= 8.5*vars.s}}"; y = "{{= 6*vars.s}}"; width = "{{= 10*vars.s}}"; height = "{{= 10*vars.s}}"; color = "{{= vars.d_accent}}" }
    text "{{i18n.module.betterChat.label}}" (style = "ph-title") { x = "{{= 22*vars.s}}"; y = "{{= 7.35*vars.s}}"; width = "{{= (vars.w-30)*vars.s}}"; height = "{{= 7.3*vars.s}}" }
    rect { position = absolute; x = 0px; y = "{{= 22*vars.s}}"; width = 100%; height = "{{= .65*vars.s}}"; fill = "{{= vars.d_hairline}}" }
    text "{{= (betterChat.timestamps ? '[14:20] ' : '') + i18n.hud.preview.chat.line1 + (betterChat.stackDuplicates ? ' [x2]' : '')}}" (style = "ph-label") { x = "{{= 8.5*vars.s}}"; y = "{{= 29*vars.s}}"; width = "{{= (vars.w-17)*vars.s}}"; height = "{{= 8*vars.s}}" }
    text "{{= (betterChat.timestamps ? '[14:21] ' : '') + i18n.hud.preview.chat.line2}}" (style = "ph-label") { x = "{{= 8.5*vars.s}}"; y = "{{= 43*vars.s}}"; width = "{{= (vars.w-17)*vars.s}}"; height = "{{= 8*vars.s}}" }
    text "{{= (betterChat.timestamps ? '[14:21] ' : '') + i18n.hud.preview.chat.line3}}" (style = "ph-small") { x = "{{= 8.5*vars.s}}"; y = "{{= 58*vars.s}}"; width = "{{= (vars.w-17)*vars.s}}"; height = "{{= 7*vars.s}}" }
  }
}

component "hud.minimap" {
  panel (id = "minimap-frame", style = "ph-frame", if = "hudEditing") {
    let w = "max(72,minimap.size)"; let h = "vars.w+((minimap.showCoords && !coordinates.enabled) ? 16 : 0)"
    let o = "minimap.opacity*theme.backgroundOpacity"
    let s = "max(.01,min(minimap.scale,width/vars.w,height/vars.h))"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(minimap.anchorX*(width-vars.w*vars.s)+minimap.offsetX,0,max(0,width-vars.w*vars.s))}}"
    y = "{{= clamp(minimap.anchorY*(height-vars.h*vars.s)+minimap.offsetY,0,max(0,height-vars.h*vars.s))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"
    overflow = visible; blur = false; background = #00000000; borderWidth = 0px
    animateEnter = false; animateLayout = false; transitionDuration = 0ms
    minimap (source = "native") { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; enterOpacity = 100%; enterOffsetY = 0px; transitionDuration = 0ms }
  }
}

component "hud.music" {
  panel (id = "music-frame", style = "ph-frame", if = "hudEditing") {
    let w = "music.hudStyle=='card' ? 204 : 232"
    let h = "music.hudStyle=='card' ? 56 : 54"
    let o = "music.opacity*theme.backgroundOpacity"
    let s = "max(.01,min(music.scale,width/vars.w,height/vars.h))"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(music.anchorX*(width-vars.w*vars.s)+music.offsetX,0,max(0,width-vars.w*vars.s))}}"
    y = "{{= clamp(music.anchorY*(height-vars.h*vars.s)+music.offsetY,0,max(0,height-vars.h*vars.s))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"
    overflow = visible; blur = false; background = #00000000; borderWidth = 0px
    animateEnter = false; animateLayout = false; transitionDuration = 0ms
    music (source = "native") { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; enterOpacity = 100%; enterOffsetY = 0px; transitionDuration = 0ms }
  }
}

component "hud.effectAlert" {
  panel (id = "effectAlert-frame", style = "ph-frame", if = "hudEditing") {
    let w = "146"; let h = "22"; let o = "vars.h_glass_o"
    let s = "max(.65,min(2,effectAlert.scale))"
    hudScale = "{{= vars.s}}"
    x = "{{= clamp(effectAlert.anchorX*(width-vars.w*vars.s)+effectAlert.offsetX,6,max(6,width-vars.w*vars.s-6))}}"
    y = "{{= clamp(effectAlert.anchorY*(height-vars.h*vars.s)+effectAlert.offsetY,6,max(6,height-vars.h*vars.s-6))}}"
    width = "{{= vars.w*vars.s}}"; height = "{{= vars.h*vars.s}}"
    borderRadius = "{{= vars.r_card*vars.s}}"
    background = "{{= vars.h_surface}}"
    borderWidth = "{{= .65*vars.s}}"; borderColor = "{{= alphaColor(vars.d_danger,.36)}}"
    circle { position = absolute; x = "{{= 8.5*vars.s}}"; y = "{{= 8.4*vars.s}}"; width = "{{= 5.2*vars.s}}"; height = "{{= 5.2*vars.s}}"; fill = "{{= vars.d_danger}}" }
    text "{{i18n.hud.preview.effectAlert}}" (style = "ph-val") { x = "{{= 19*vars.s}}"; y = 0px; width = "{{= (vars.w-27)*vars.s}}"; height = 100%; fontSize = "{{= 6.8*vars.s}}" }
  }
}

component "hud.crosshair" {
  crosshair (id = "crosshair-native", source = "native", if = "{{= hudEditing || (crosshair.enabled && crosshairVisible)}}") {
    position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; enterOpacity = 100%; enterOffsetY = 0px; transitionDuration = 0ms
  }
}
