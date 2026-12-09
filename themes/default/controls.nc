style class nc-ctrl-btn {
  background = "{{= vars.t_off}}"
  color = "{{= vars.d_text}}"
  borderWidth = "{{= theme.borderWidth*.92}}"
  borderColor = "{{= vars.d_well_border}}"
  borderRadius = "{{= vars.r_ctrl}}"
  padding = "0px 8px"
  textAlign = center
  fontFamily = studio-sans-medium
  fontSize = 6.8px
  height = 22px
  hoverScale = 1
  pressScale = .975
  transitionDuration = 160ms
  easing = "spring-snappy"
  hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
  active { background = "{{= vars.t_on_solid}}"; borderColor = "{{= vars.t_ring}}"; color = "{{= vars.d_text}}" }
}

style class nc-ctrl-primary {
  background = "{{= vars.d_accent}}"
  color = "{{= vars.d_on_accent}}"
  borderWidth = 0px
  borderRadius = "{{= vars.r_ctrl}}"
  padding = "0px 10px"
  textAlign = center
  height = 22px
  fontFamily = studio-sans-medium
  fontSize = 6.8px
  hoverScale = 1
  pressScale = .97
  transitionDuration = 160ms
  easing = "spring-snappy"
  hover { background = "{{= lerpColor(vars.d_accent,vars.d_surface,.12)}}" }
}

style class nc-sheet {
  background = "{{= vars.d_surface}}"
  color = "{{= vars.d_text}}"
  borderWidth = "{{= min(2.4,theme.borderWidth*1.16)}}"
  borderColor = "{{= vars.d_border_hi}}"
  borderRadius = "{{= vars.r_outer}}"
  layout = column
  padding = 10px
  gap = 6px
  animateEnter = true
  enterOpacity = 0%
  enterOffsetY = 6px
  enterDuration = 210ms
  exitDuration = 140ms
  transitionDuration = 190ms
  easing = "spring-snappy"
  surfaceOpacity = 100%
  backgroundOpacity = 100%
}

style class nc-editor-glass {
  blur = "{{= theme.effects.backgroundBlur}}"
  backgroundOpacity = "{{= vars.h_glass_o}}"
  tintOpacity = -1
}

style class nc-label {
  height = 14px; fontFamily = studio-sans-medium; fontSize = 7.8px; color = "{{= vars.d_text}}"; padding = 0px
}

style class nc-note {
  height = 24px; fontSize = 6.4px; lineHeight = 1.36; textOverflow = wrap; color = "{{= vars.d_muted}}"; padding = 0px
}

style class nc-editor-control { height = 24px; fontSize = 6.9px }
style class nc-editor-slider { height = 31px; fontSize = 6.8px }

// Quiet boxed toggle row (.ctrl-row + .nc-switch from styles.css)
component "element.toggle" {
  layout = absolute
  rect {
    position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; radius = "{{= vars.r_ctrl}}"
    fill = "{{= vars.t_off}}"; stroke = "{{= vars.d_well_border}}"; strokeWidth = "{{= theme.borderWidth*.92}}"
  }
  toggle (id = "{{elementId}}", bind = "{{bind}}", visual = "none", text = "{{label}}", tooltip = "{{tooltipText}}") {
    width = 100%; height = 100%; padding = 0px; background = #00000000; borderWidth = 0px; borderRadius = "{{= vars.r_ctrl}}"
    hoverScale = 1; pressScale = .995
    hover { background = "{{= vars.is_light ? '#FFFFFF66' : '#FFFFFF08'}}" }
    text "{{label}}" { position = absolute; x = 8px; y = 0px; width = "{{= max(0,boxWidth-46)}}"; height = 100%; fontSize = 7.2px; color = "{{= vars.d_subtle}}" }
    rect {
      position = absolute; right = 8px; y = 50%; anchorY = .5; width = 26px; height = 14px; radius = 7px
      fill = "{{= active ? vars.d_sw_track_on : vars.d_sw_track_off}}"
      stroke = "{{= active ? '#00000000' : vars.d_border_hi}}"; strokeWidth = .6px
      animateValue = true; transitionDuration = 170ms; easing = "spring-snappy"
    }
    circle {
      position = absolute; right = "{{= active ? 10.25 : 22.25}}"; y = 50%; anchorY = .5; width = 9.5px; height = 9.5px
      fill = "{{= active ? vars.d_sw_knob_on : vars.d_sw_knob_off}}"
      animateLayout = true; animateValue = true; transitionDuration = 180ms; easing = "spring-snappy"
    }
  }
}

component "element.toggle.compact" {
  layout = absolute
  rect {
    position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; radius = "{{= vars.r_ctrl}}"
    fill = "{{= vars.t_off}}"; stroke = "{{= vars.d_well_border}}"; strokeWidth = "{{= theme.borderWidth*.92}}"
  }
  toggle (id = "{{elementId}}", bind = "{{bind}}", visual = "none", text = "{{label}}", tooltip = "{{tooltipText}}") {
    width = 100%; height = 100%; padding = 0px; background = #00000000; borderWidth = 0px; borderRadius = "{{= vars.r_ctrl}}"
    hoverScale = 1; pressScale = .995
    hover { background = "{{= vars.is_light ? '#FFFFFF66' : '#FFFFFF08'}}" }
    text "{{label}}" { position = absolute; x = 8px; y = 0px; width = "{{= max(0,boxWidth-42)}}"; height = 100%; fontSize = 7.0px; color = "{{= vars.d_subtle}}" }
    rect {
      position = absolute; right = 8px; y = 50%; anchorY = .5; width = 25px; height = 13.5px; radius = 6.75px
      fill = "{{= active ? vars.d_sw_track_on : vars.d_sw_track_off}}"
      stroke = "{{= active ? '#00000000' : vars.d_border_hi}}"; strokeWidth = .6px
      animateValue = true; transitionDuration = 160ms; easing = "spring-snappy"
    }
    circle {
      position = absolute; right = "{{= active ? 10.25 : 21.75}}"; y = 50%; anchorY = .5; width = 9px; height = 9px
      fill = "{{= active ? vars.d_sw_knob_on : vars.d_sw_knob_off}}"
      animateLayout = true; animateValue = true; transitionDuration = 175ms; easing = "spring-snappy"
    }
  }
}

// Precision boxed 2-row glass slider (.p-slider from styles.css — entire card is draggable!)
component "element.slider" {
  layout = absolute
  rect {
    position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; radius = "{{= vars.r_ctrl}}"
    fill = "{{= vars.t_off}}"; stroke = "{{= vars.d_well_border}}"; strokeWidth = "{{= theme.borderWidth*.92}}"
  }
  text "{{label}}" { position = absolute; x = 8px; y = 4.5px; width = "{{= max(0,boxWidth-64)}}"; height = 10px; fontSize = 7.0px; color = "{{= vars.d_subtle}}" }
  text "{{= format(clamp(value,min,max),'decimal:2')}}{{unit}}" {
    position = absolute; right = 8px; y = 4.5px; width = 48px; height = 10px
    fontFamily = geist-mono; fontSize = 6.6px; textAlign = right; color = "{{= vars.d_text}}"
    textMotion = numeric; animateValue = true; transitionDuration = 150ms
  }
  slider (id = "{{elementId}}", bind = "{{bind}}", min = "{{min}}", max = "{{max}}", step = "{{step}}", value-scale = "{{valueScale}}", value-offset = "{{valueOffset}}", visual = "none", text = "{{label}}", tooltip = "{{tooltipText}}") {
    position = absolute; x = 8px; y = 0px; width = "{{= max(0,boxWidth-16)}}"; height = 100%; padding = 0px; borderWidth = 0px; background = #00000000; hoverScale = 1; pressScale = 1
    rect { position = absolute; x = 0px; y = 21px; width = 100%; height = 3.5px; radius = 1.75px; fill = "{{= vars.d_well}}"; stroke = "{{= vars.d_hairline}}"; strokeWidth = "{{= theme.borderWidth*.75}}" }
    rect (if = "{{= ratio > .01}}") { position = absolute; x = 0px; y = 21px; width = "{{= clamp((5+clamp(ratio,0,1)*max(0,boxWidth-10))-3.6,2,max(2,boxWidth))}}"; height = 3.5px; radius = 1.75px; fill = "{{= vars.d_accent}}"; animateLayout = false }
    circle {
      position = absolute; x = "{{= 5+clamp(ratio,0,1)*max(0,boxWidth-10)}}"; y = 22.75px; anchorX = .5; anchorY = .5
      width = 10.4px; height = 10.4px
      fill = "{{= setAlphaColor(vars.d_surface,1)}}"
      animateLayout = false
    }
    circle {
      position = absolute; x = "{{= 5+clamp(ratio,0,1)*max(0,boxWidth-10)}}"; y = 22.75px; anchorX = .5; anchorY = .5
      width = 7.6px; height = 7.6px
      fill = "{{= vars.d_accent}}"
      animateLayout = false
    }
  }
}

component "element.slider.compact" {
  layout = absolute
  rect {
    position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; radius = "{{= vars.r_ctrl}}"
    fill = "{{= vars.t_off}}"; stroke = "{{= vars.d_well_border}}"; strokeWidth = "{{= theme.borderWidth*.92}}"
  }
  text "{{label}}" { position = absolute; x = 8px; y = 0px; width = "{{= max(0,boxWidth-96)}}"; height = 100%; fontSize = 6.7px; color = "{{= vars.d_subtle}}" }
  text "{{= format(clamp(value,min,max),'decimal:1')}}" { position = absolute; right = 54px; width = 32px; height = 100%; fontSize = 6.2px; fontFamily = geist-mono; textAlign = right; color = "{{= vars.d_text}}" }
  slider (id = "{{elementId}}", bind = "{{bind}}", min = "{{min}}", max = "{{max}}", step = "{{step}}", value-scale = "{{valueScale}}", value-offset = "{{valueOffset}}", visual = "none", text = "{{label}}", tooltip = "{{tooltipText}}") {
    position = absolute; right = 8px; width = 42px; height = 100%; padding = 0px; background = #00000000; borderWidth = 0px; hoverScale = 1; pressScale = 1
    rect { position = absolute; x = 0px; y = 50%; anchorY = .5; width = 100%; height = 3px; radius = 1.5px; fill = "{{= vars.d_well}}" }
    rect (if = "{{= ratio > .01}}") { position = absolute; x = 0px; y = 50%; anchorY = .5; width = "{{= clamp((4.5+clamp(ratio,0,1)*max(0,boxWidth-9))-3.1,2,max(2,boxWidth))}}"; height = 3px; radius = 1.5px; fill = "{{= vars.d_accent}}"; animateLayout = false }
    circle { position = absolute; x = "{{= 4.5+clamp(ratio,0,1)*max(0,boxWidth-9)}}"; y = 50%; anchorX = .5; anchorY = .5; width = 9.2px; height = 9.2px; fill = "{{= setAlphaColor(vars.d_surface,1)}}"; animateLayout = false }
    circle { position = absolute; x = "{{= 4.5+clamp(ratio,0,1)*max(0,boxWidth-9)}}"; y = 50%; anchorX = .5; anchorY = .5; width = 6.6px; height = 6.6px; fill = "{{= vars.d_accent}}"; animateLayout = false }
  }
}

component "element.choice" (scope = "nc-choice.{{elementId}}") {
  intrinsicHeight = true; layout = column; width = 100%; height = auto; padding = 0px; gap = 3px
  text "{{label}}" { width = 100%; height = 10px; padding = "0px 0px 0px 2px"; fontSize = 6.9px; color = "{{= vars.d_muted}}" }
  button (id = "{{elementId}}", action = "local-toggle:expanded", tooltip = "{{tooltipText}}") {
    width = 100%; height = 24px; layout = absolute; padding = 0px
    background = "{{= vars.t_off}}"
    borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= local.expanded ? vars.t_ring : vars.d_well_border}}"; borderRadius = "{{= vars.r_ctrl}}"
    hoverScale = 1; pressScale = .99; transitionDuration = 160ms; easing = "spring-snappy"
    hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
    text "{{chosenLabel}}" { position = absolute; x = 8px; y = 0px; width = "{{= max(0,boxWidth-28)}}"; height = 100%; fontFamily = studio-sans-medium; fontSize = 7.1px; color = "{{= vars.d_text}}" }
    icon (src = "{{= local.expanded ? 'chevron-up' : 'chevron-down'}}") { position = absolute; right = 8px; y = 8.5px; width = 7px; height = 7px; color = "{{= vars.d_muted}}" }
  }
  panel (if = "local.expanded") {
    width = 100%; layout = column; padding = 3px; gap = 2px
    background = "{{= setAlphaColor(vars.d_surface,1)}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_border_hi}}"; borderRadius = "{{= vars.r_ctrl}}"
    overflow = hidden; animateEnter = true; enterOpacity = 0%; enterOffsetY = -3px; enterDuration = 170ms; exitDuration = 110ms; easing = "spring-snappy"
    repeat (source = "choiceOptions", as = "option", key = "{{option.value}}") { layout = column; width = 100%
      button (id = "option.{{elementId}}.{{option.value}}", action = "sequence:set:{{bind}}:{{option.value}};local-set:expanded:false") {
        width = 100%; height = 19px; layout = absolute; padding = 0px; borderRadius = "{{= vars.r_sm}}"; borderWidth = "{{= option.selected ? .55 : 0}}"; pressScale = .99
        background = "{{= option.selected ? vars.t_on_solid : '#00000000'}}"
        borderColor = "{{= option.selected ? vars.t_on_border : '#00000000'}}"
        hover { background = "{{= vars.t_off_hover}}" }
        text "{{option.label}}" { position = absolute; x = 6px; y = 0px; width = "{{= max(0,boxWidth-22)}}"; height = 100%; fontFamily = "{{= option.selected ? 'studio-sans-medium' : 'studio-sans'}}"; fontSize = 6.7px; color = "{{= option.selected ? vars.d_text : vars.d_subtle}}" }
        icon (src = "check", if = "option.selected") { position = absolute; right = 6px; y = 5.5px; width = 8px; height = 8px; strokeWidth = 1.9px; color = "{{= vars.d_text}}" }
      }
    }
  }
}

// Sunken segmented track with frosted illuminated active option (.seg-track / .seg-opt.active)
component "element.choice.segmented" {
  intrinsicHeight = true; layout = column; width = 100%; height = auto; padding = 0px; gap = 3px
  text "{{label}}" (if = "{{= len(label)>0}}") { width = 100%; height = 10px; padding = "0px 0px 0px 2px"; fontSize = 6.9px; color = "{{= vars.d_muted}}" }
  panel (id = "{{elementId}}") {
    width = 100%; height = 21px; layout = row; padding = 2px; gap = 2px
    background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_well_border}}"
    repeat (source = "choiceOptions", as = "option", key = "{{option.value}}") { width = 100%; height = 100%; layout = row; gap = 2px
      button (id = "option.{{elementId}}.{{option.value}}", action = "set:{{bind}}:{{option.value}}") {
        grow = 1; height = 100%; padding = 0px; borderRadius = "{{= vars.r_sm}}"; borderWidth = "{{= option.selected ? .55 : 0}}"
        background = "{{= option.selected ? vars.t_on_solid : '#00000000'}}"
        borderColor = "{{= option.selected ? vars.t_on_border : '#00000000'}}"
        hoverScale = 1; pressScale = .975; transitionDuration = 160ms; easing = "spring-snappy"
        hover { background = "{{= option.selected ? vars.t_on_solid : vars.t_off}}" }
        text "{{option.label}}" { width = 100%; height = 100%; textAlign = center; fontFamily = studio-sans-medium; fontSize = 6.9px; color = "{{= option.selected ? vars.d_text : vars.d_muted}}" }
      }
    }
  }
}

component "element.color" {
  layout = absolute
  rect {
    position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; radius = "{{= vars.r_ctrl}}"
    fill = "{{= vars.t_off}}"; stroke = "{{= vars.d_well_border}}"; strokeWidth = "{{= theme.borderWidth*.92}}"
  }
  color (id = "{{elementId}}", bind = "{{bind}}", visual = "none", text = "{{label}}", tooltip = "{{tooltipText}}") {
    width = 100%; height = 100%; padding = 0px
    background = #00000000; borderWidth = 0px; borderRadius = "{{= vars.r_ctrl}}"; pressScale = .995
    hover { background = "{{= vars.is_light ? '#FFFFFF66' : '#FFFFFF08'}}" }
    text "{{label}}" { position = absolute; x = 8px; y = 0px; width = "{{= max(0,boxWidth-52)}}"; height = 100%; fontSize = 7.1px; color = "{{= vars.d_subtle}}" }
    rect { position = absolute; right = 6px; y = 50%; anchorY = .5; width = 32px; height = 17px; radius = "{{= vars.r_sm}}"; fill = "{{= vars.d_well}}"; stroke = "{{= vars.d_well_border}}"; strokeWidth = .55px }
    color-swatch (id = "{{elementId}}.preview", bind = "{{bind}}") { position = absolute; right = 23px; y = 50%; anchorY = .5; width = 11px; height = 11px; borderRadius = "{{= min(vars.r_sm,5.5)}}" }
    rect { position = absolute; right = 23px; y = 50%; anchorY = .5; width = 11px; height = 11px; radius = "{{= min(vars.r_sm,5.5)}}"; fill = #00000000; stroke = "{{= vars.d_border_hi}}"; strokeWidth = .55px }
    icon (src = "chevron-down") { position = absolute; right = 10px; y = 50%; anchorY = .5; width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" }
  }
}

component "element.color.inline" (scope = "nc-color.{{elementId}}") {
  intrinsicHeight = true; layout = column; width = 100%; height = auto; padding = 0px; gap = 4px
  button (id = "{{elementId}}", action = "local-toggle:expanded", tooltip = "{{tooltipText}}") {
    width = 100%; height = 24px; layout = absolute; padding = 0px
    background = "{{= vars.t_off}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= local.expanded ? vars.t_ring : vars.d_well_border}}"; borderRadius = "{{= vars.r_ctrl}}"; pressScale = .995
    hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
    text "{{label}}" { position = absolute; x = 8px; y = 0px; width = "{{= max(0,boxWidth-52)}}"; height = 100%; fontSize = 6.8px; color = "{{= vars.d_subtle}}" }
    rect { position = absolute; right = 6px; y = 50%; anchorY = .5; width = 32px; height = 17px; radius = "{{= vars.r_sm}}"; fill = "{{= vars.d_well}}"; stroke = "{{= vars.d_well_border}}"; strokeWidth = .55px }
    color-swatch (id = "{{elementId}}.preview", bind = "{{bind}}") { position = absolute; right = 23px; y = 50%; anchorY = .5; width = 11px; height = 11px; borderRadius = "{{= min(vars.r_sm,5.5)}}" }
    rect { position = absolute; right = 23px; y = 50%; anchorY = .5; width = 11px; height = 11px; radius = "{{= min(vars.r_sm,5.5)}}"; fill = #00000000; stroke = "{{= vars.d_border_hi}}"; strokeWidth = .55px }
    icon (src = "chevron-down") { position = absolute; right = 10px; y = 50%; anchorY = .5; width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" }
  }
  panel (if = "local.expanded") {
    width = 100%; layout = column; padding = "6px 7px"; gap = 4px
    background = "{{= setAlphaColor(lerpColor(vars.d_bg,vars.d_surface,.4),1)}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_border_hi}}"; borderRadius = "{{= vars.r_ctrl}}"
    animateEnter = true; enterOpacity = 0%; enterOffsetY = -3px; enterDuration = 180ms; exitDuration = 120ms; easing = "spring-snappy"; overflow = hidden
    color-plane (id = "{{elementId}}.plane", bind = "{{bind}}") { width = 100%; height = 42px; borderRadius = "{{= vars.r_sm}}"; hoverScale = 1; pressScale = 1 }
    hue-strip (id = "{{elementId}}.hue", bind = "{{bind}}") { width = 100%; height = 7px; borderRadius = 3.5px; hoverScale = 1; pressScale = 1 }
    alpha-strip (id = "{{elementId}}.alpha", bind = "{{bind}}") { width = 100%; height = 7px; borderRadius = 3.5px; hoverScale = 1; pressScale = 1 }
    row { width = 100%; height = 18px; gap = 4px; align = center
      input (id = "{{elementId}}.hex", bind = "{{bind}}", format = "hex", maxlength = "9") { blur = false; grow = 1; height = 18px; fontFamily = geist-mono; fontSize = 6.3px; borderRadius = "{{= vars.r_sm}}"; background = "{{= vars.d_well}}"; color = "{{= vars.d_text}}" }
      color-swatch (bind = "{{bind}}") { width = 18px; height = 18px; borderRadius = "{{= vars.r_sm}}" }
    }
    row { width = 100%; height = 11px; gap = 0px; align = center
      button (action = "set:{{bind}}:#3478F6") { width = 11px; height = 11px; padding = 0px; background = #3478F6; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{bind}}:#9270E8") { width = 11px; height = 11px; padding = 0px; background = #9270E8; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{bind}}:#E66AA4") { width = 11px; height = 11px; padding = 0px; background = #E66AA4; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{bind}}:#E55656") { width = 11px; height = 11px; padding = 0px; background = #E55656; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{bind}}:#ED9141") { width = 11px; height = 11px; padding = 0px; background = #ED9141; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{bind}}:#E5B63C") { width = 11px; height = 11px; padding = 0px; background = #E5B63C; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{bind}}:#65A65A") { width = 11px; height = 11px; padding = 0px; background = #65A65A; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{bind}}:#169D83") { width = 11px; height = 11px; padding = 0px; background = #169D83; borderRadius = 5.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
    }
    row { width = 100%; height = 16px; gap = 4px
      button "{{i18n.ui.copy}}" (id = "{{elementId}}.copy", style = "nc-ctrl-btn", action = "clipboard-copy:{{bind}}") { grow = 1; height = 16px; fontSize = 6.3px; borderRadius = "{{= vars.r_sm}}" }
      button "{{i18n.ui.paste}}" (id = "{{elementId}}.paste", style = "nc-ctrl-btn", action = "clipboard-paste:{{bind}}") { grow = 1; height = 16px; fontSize = 6.3px; borderRadius = "{{= vars.r_sm}}" }
    }
  }
}

component "color-picker" {
  panel (id = "color-dialog", style = "nc-sheet") {
    blur = "{{= theme.effects.backgroundBlur}}"
    background = "{{= setAlphaColor(vars.d_surface,1)}}"; backgroundOpacity = "{{= vars.h_glass_o}}"; surfaceOpacity = 100%; tintOpacity = -1
    let cp-w = "min(188,width-16)"; let cp-h = "min(228,height-16)"
    position = absolute
    x = "{{= clamp(anchor.x+anchor.width+6+vars.cp_w<width-8 ? anchor.x+anchor.width+6 : anchor.x-vars.cp_w-6,8,max(8,width-vars.cp_w-8))}}"
    y = "{{= clamp(anchor.y,8,max(8,height-vars.cp_h-8))}}"
    width = "{{= vars.cp_w}}"; height = "{{= vars.cp_h}}"; padding = 8px; gap = 6px; borderRadius = "{{= vars.r_outer}}"
    row { width = 100%; height = 16px; gap = 4px; align = center
      text "{{colorLabel}}" { grow = 1; height = 100%; fontFamily = studio-sans-medium; fontSize = 7.4px; color = "{{= vars.d_text}}" }
      button (id = "color-done", action = "color-close", style = "nc-ctrl-btn") { width = 16px; height = 16px; padding = 0px; borderRadius = "{{= vars.r_sm}}"; layout = row; align = center; justify = center; icon (src = "close") { width = 7px; height = 7px; color = "{{= vars.d_muted}}" } }
    }
    color-plane (id = "color-plane", bind = "{{colorBind}}") { width = 100%; grow = 1; minHeight = 44px; borderRadius = "{{= vars.r_ctrl}}"; hoverScale = 1; pressScale = 1 }
    hue-strip (id = "color-hue", bind = "{{colorBind}}") { width = 100%; height = 8px; borderRadius = 4px; hoverScale = 1; pressScale = 1 }
    alpha-strip (id = "color-alpha", bind = "{{colorBind}}") { width = 100%; height = 8px; borderRadius = 4px; hoverScale = 1; pressScale = 1 }
    row { width = 100%; height = 20px; gap = 4px; align = center
      input (id = "color-hex", bind = "{{colorBind}}", format = "hex", maxlength = "9") { blur = false; grow = 1; height = 20px; fontFamily = geist-mono; fontSize = 6.5px; borderRadius = "{{= vars.r_sm}}"; background = "{{= vars.d_well}}"; color = "{{= vars.d_text}}" }
      color-swatch (bind = "{{colorBind}}") { width = 20px; height = 20px; borderRadius = "{{= vars.r_sm}}" }
    }
    row { width = 100%; height = 13px; gap = 0px; align = center
      button (action = "set:{{colorBind}}:#3478F6") { width = 13px; height = 13px; padding = 0px; background = #3478F6; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{colorBind}}:#9270E8") { width = 13px; height = 13px; padding = 0px; background = #9270E8; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{colorBind}}:#E66AA4") { width = 13px; height = 13px; padding = 0px; background = #E66AA4; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{colorBind}}:#E55656") { width = 13px; height = 13px; padding = 0px; background = #E55656; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{colorBind}}:#ED9141") { width = 13px; height = 13px; padding = 0px; background = #ED9141; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{colorBind}}:#E5B63C") { width = 13px; height = 13px; padding = 0px; background = #E5B63C; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{colorBind}}:#65A65A") { width = 13px; height = 13px; padding = 0px; background = #65A65A; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
      spacer { grow = 1; height = 1px }
      button (action = "set:{{colorBind}}:#169D83") { width = 13px; height = 13px; padding = 0px; background = #169D83; borderRadius = 6.5px; borderWidth = .5px; borderColor = "{{= vars.d_border}}" }
    }
    row { width = 100%; height = 19px; gap = 4px
      button "{{i18n.ui.copy}}" (style = "nc-ctrl-btn", action = "clipboard-copy:{{colorBind}}") { grow = 1; height = 19px; fontSize = 6.4px }
      button "{{i18n.ui.paste}}" (style = "nc-ctrl-btn", action = "clipboard-paste:{{colorBind}}") { grow = 1; height = 19px; fontSize = 6.4px }
    }
  }
}

component "menu.backdrop" {
  layout = absolute; width = 100%; height = 100%
  rect {
    position = absolute; x = 0px; y = 0px; width = 100%; height = 100%
    fill = "{{= alphaColor(vars.is_light ? '#0E1525' : '#04060B', (vars.is_light ? .03 : .08) * menuFade)}}"
  }
}

component "overlay.tooltip" {
  let max-width = 216px; let viewport-margin = 8px; let padding-x = 7.5px; let padding-y = 3.5px
  let arrow-width = 7px; let arrow-height = 3.5px; let side-offset = 4px; let delay = 140ms
  fontFamily = studio-sans-medium; fontSize = 6.5px; lineHeight = 1.28
  panel (id = "hover-tooltip") {
    let arrow-width = 7px; let arrow-height = 3.5px
    position = absolute; x = "{{tooltip.x}}"; y = "{{tooltip.y}}"
    width = "{{= tooltip.width+tooltip.paddingX*2}}"; height = "{{= tooltip.height+tooltip.paddingY*2}}"
    padding = "{{tooltip.paddingY}}px {{tooltip.paddingX}}px"
    background = "{{= vars.is_user_custom ? (vars.is_light ? setAlphaColor(theme.surface,1) : setAlphaColor(lerpColor(theme.surface,'#000000',.28),1)) : (vars.is_light ? '#F8FAFFFF' : '#12151EFF')}}"
    borderWidth = "{{= theme.borderWidth}}"
    borderColor = "{{= vars.is_user_custom ? alphaColor(theme.text,.24) : (vars.is_light ? '#0F172A28' : '#FFFFFF28')}}"
    borderRadius = "{{= vars.r_ctrl}}"
    surfaceOpacity = 100%; backgroundOpacity = "{{= max(.35,vars.h_glass_o)}}"; tintOpacity = -1
    animateEnter = true; enterOpacity = 0%; enterScale = .95; enterOffsetY = "{{= tooltip.arrowSide=='top' ? -3 : 3}}"; enterDuration = 140ms; exitDuration = 95ms; easing = "spring-snappy"
    text "{{tooltip.text}}" (id = "hover-tooltip-text") {
      width = 100%; height = 100%; padding = 0px; fontFamily = studio-sans-medium; fontSize = 6.5px; lineHeight = 1.28
      textOverflow = wrap; color = "{{= vars.d_text}}"
    }
  }
}

component "overlay.notification" {
  fontFamily = studio-sans-medium; fontSize = 6.9px; lineHeight = 1.35
  panel (id = "notification") {
    blur = "{{= theme.effects.backgroundBlur}}"
    position = absolute; x = 50%; anchorX = .5; y = "{{= viewportHeight-44}}"; width = "{{= min(viewportWidth-24,notification.width+34)}}"; height = 26px; layout = absolute; padding = 0px
    background = "{{= vars.h_surface}}"; borderWidth = "{{= theme.borderWidth}}"; borderColor = "{{= vars.d_border_hi}}"; borderRadius = "{{= vars.r_card}}"
    animateEnter = true; enterOpacity = 0%; enterOffsetY = 8px; enterDuration = 230ms; exitDuration = 160ms; easing = "spring-bouncy"; backgroundOpacity = "{{= vars.h_glass_o}}"; surfaceOpacity = 100%
    circle { position = absolute; x = 10px; y = 10px; width = 6px; height = 6px; fill = "{{= vars.d_accent}}" }
    text "{{notification.text}}" { position = absolute; x = 22px; width = "{{= max(0,boxWidth-32)}}"; height = 100%; padding = 0px; fontSize = 6.9px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
  }
}

component "editor.behavior" {
  let edge-inset = 0px; let snap-inset = 0px; let snap-distance = 7px; let keyboard-fast-step = 10px; let scale-wheel-step = .05
  let compact-width = 1100px; let compact-height = 530px
  let toolbar-compact-width = 390px; let toolbar-width = 880px; let toolbar-compact-height = 28px; let toolbar-height = 34px
  let toolbar-compact-y = 8px; let toolbar-y = 10px; let toolbar-compact-padding = 3px; let toolbar-padding = 4px; let toolbar-compact-gap = 2px; let toolbar-gap = 3px
  let inspector-inset = 12px; let inspector-top = 56px; let inspector-width = 196px; let viewmodel-inspector-width = 212px; let inspector-min-size = 24px
  let inspector-max-height = 290px; let inspector-base-height = 96px; let inspector-row-height = 36px; let viewmodel-inspector-height = 242px; let fire-inspector-height = 176px
}

component "editor.chrome" {
  panel (id = "editor-toolbar", style = "nc-editor-glass") {
    position = absolute; x = 50%; anchorX = .5; y = "{{editorToolbarY}}"; width = "{{editorToolbarWidth}}"; maxWidth = 96%; height = "{{editorToolbarHeight}}"; layout = row; align = center; padding = "{{editorToolbarPadding}}"; gap = "{{editorToolbarGap}}"
    background = "{{= vars.d_surface}}"; borderWidth = "{{= min(2.4,theme.borderWidth*1.08)}}"; borderColor = "{{= vars.d_border_hi}}"; borderRadius = "{{= vars.r_outer}}"; surfaceOpacity = 100%
    animateEnter = true; enterOpacity = 0%; enterOffsetY = -6px; enterDuration = 220ms; exitDuration = 150ms; easing = "spring-snappy"
    repeat (source = "editorTargets", as = "target") { layout = row; grow = 1; height = 100%; gap = 2px
      button "{{= editorCompact ? '' : target.label}}" (id = "editor-target-{{target.id}}", action = "editor-target:{{target.id}}", tooltip = "{{target.label}}", style = "nc-ctrl-btn") {
        grow = 1; height = 100%; padding = 0px; borderWidth = "{{= editorTarget==target.id ? .65 : .5}}"; borderRadius = "{{= vars.r_ctrl}}"; fontSize = 6.5px
        background = "{{= editorTarget==target.id ? vars.t_on_solid : vars.t_off}}"
        borderColor = "{{= editorTarget==target.id ? vars.t_ring : vars.d_well_border}}"
        color = "{{= editorTarget==target.id ? vars.d_text : vars.d_subtle}}"
        icon (src = "{{target.icon}}", if = "{{= editorCompact}}") { position = absolute; x = 50%; y = 50%; anchorX = .5; anchorY = .5; width = 10px; height = 10px; color = "{{= editorTarget==target.id ? vars.d_text : vars.d_subtle}}" }
      }
    }
    rect { width = .6px; height = 60%; fill = "{{= vars.d_border_hi}}" }
    button "{{i18n.ui.done}}" (id = "editor-done", action = "editor-done", style = "nc-ctrl-primary") { width = "{{= editorCompact ? 48 : 66}}"; height = 100%; grow = 0; padding = 0px; fontSize = 6.8px; borderRadius = "{{= vars.r_ctrl}}" }
  }
}

component "editor.inspector" {
  panel (id = "editor-inspector", style = "nc-sheet nc-editor-glass") {
    position = absolute; x = "{{editorInspectorX}}"; y = "{{editorInspectorY}}"; width = "{{editorInspectorWidth}}"; height = "{{editorInspectorHeight}}"; overflow = scroll; scrollbarWidth = 1.5px; scrollStep = 24px; scrollDuration = 160ms
    text "{{editorSelectedLabel}}" (style = "nc-label") { height = 16px; fontSize = 8.2px }
    rect { width = 100%; height = .6px; fill = "{{= vars.d_hairline}}" }
    slider "{{editorScaleLabel}}" (id = "editor-scale", style = "nc-editor-slider", bind = "{{editorScaleBind}}", min = "{{editorScaleMin}}", max = "{{editorScaleMax}}", step = "{{editorScaleStep}}") { height = 31px }
    toggle "{{editorSnapLabel}}" (style = "nc-editor-control", if = "!editorTarget=crosshair", bind = "hud.snap", visual = "compact")
    button "{{editorDrawLabel}}" (id = "editor-draw-crosshair", style = "nc-ctrl-btn", if = "editorTarget=crosshair", action = "editor-crosshair") { width = 100%; height = 22px }
    repeat (source = "editorControls", as = "control", key = "{{control.bind}}") {
      layout = column; width = 100%; gap = 6px
      toggle "{{control.label}}" (id = "{{control.bind}}", style = "nc-editor-control", if = "control.kind=toggle", bind = "{{control.bind}}", visual = "compact")
      slider "{{control.label}}" (id = "{{control.bind}}", style = "nc-editor-slider", if = "control.kind=slider", bind = "{{control.bind}}", min = "{{control.min}}", max = "{{control.max}}", step = "{{control.step}}") { height = 31px }
      column (if = "control.kind=input") { width = 100%; gap = 3px; text "{{control.label}}" { height = 9px; fontSize = 6.8px; color = "{{= vars.d_muted}}" }; input (id = "{{control.bind}}", bind = "{{control.bind}}", maxlength = "128") { width = 100%; height = 22px } }
      color "{{control.label}}" (id = "{{control.bind}}", style = "nc-editor-control", if = "control.kind=color", bind = "{{control.bind}}")
      choice "{{control.label}}" (id = "{{control.bind}}", style = "nc-editor-control", if = "control.kind=choice", bind = "{{control.bind}}", options = "{{control.options}}", option-labels = "{{control.optionLabels}}")
    }
  }
}

component "editor.selection" {
  layout = absolute
  rect (if = "selection.visible") { position = absolute; x = "{{= max(.5,selection.x-2)}}"; y = "{{= max(.5,selection.y-2)}}"; width = "{{= max(0,min(width-.5,selection.x+selection.width+2)-max(.5,selection.x-2))}}"; height = "{{= max(0,min(height-.5,selection.y+selection.height+2)-max(.5,selection.y-2))}}"; radius = "{{= vars.r_card}}"; fill = #00000000; stroke = "{{= alphaColor(vars.d_accent,.85)}}"; strokeWidth = .9px }
  rect (id = "editor-resize-handle", if = "selection.visible") { position = absolute; x = "{{= clamp(selection.x+selection.width-4,0,max(0,width-8))}}"; y = "{{= clamp(selection.y+selection.height-4,0,max(0,height-8))}}"; width = 8px; height = 8px; radius = 4px; fill = "{{= vars.d_accent}}"; stroke = "{{= vars.d_surface}}"; strokeWidth = .9px }
}

component "editor.guides" {
  layout = absolute
  rect (if = "guides.vertical") { position = absolute; x = "{{guides.x}}"; width = .65px; height = 100%; fill = "{{= alphaColor(vars.d_accent,.6)}}" }
  rect (if = "guides.horizontal") { position = absolute; y = "{{guides.y}}"; width = 100%; height = .65px; fill = "{{= alphaColor(vars.d_accent,.6)}}" }
}

component "editor.viewmodel" {
  panel (id = "viewmodel-inspector", style = "nc-sheet nc-editor-glass") {
    position = absolute; x = "{{editorInspectorX}}"; y = "{{editorInspectorY}}"; width = "{{editorInspectorWidth}}"; height = "{{editorInspectorHeight}}"; overflow = scroll; scrollbarWidth = 1.5px
    text "{{i18n.ui.transform}}" (style = "nc-label") { height = 16px; fontSize = 8.2px }
    text "{{i18n.ui.click_the_item_or_hand}}" (style = "nc-note", if = "!viewmodelSelected")
    row { blur = false; width = 100%; height = 24px; layout = row; padding = 2px; gap = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_well_border}}"
      button "{{i18n.editor.mainHand}}" (id = "viewmodel-hand-main", action = "viewmodel-hand:main", style = "nc-ctrl-btn") { grow = 1; height = 100%; padding = 0px; borderWidth = "{{= viewmodelActiveHand=='main' ? .5 : 0}}"; borderRadius = "{{= vars.r_sm}}"; fontSize = 6.6px; background = "{{= viewmodelActiveHand=='main' ? vars.t_on_solid : '#00000000'}}"; borderColor = "{{= vars.t_on_border}}"; color = "{{= viewmodelActiveHand=='main' ? vars.d_text : vars.d_muted}}" }
      button "{{i18n.editor.offHand}}" (id = "viewmodel-hand-off", action = "viewmodel-hand:off", style = "nc-ctrl-btn") { grow = 1; height = 100%; padding = 0px; borderWidth = "{{= viewmodelActiveHand=='off' ? .5 : 0}}"; borderRadius = "{{= vars.r_sm}}"; fontSize = 6.6px; background = "{{= viewmodelActiveHand=='off' ? vars.t_on_solid : '#00000000'}}"; borderColor = "{{= vars.t_on_border}}"; color = "{{= viewmodelActiveHand=='off' ? vars.d_text : vars.d_muted}}" }
    }
    row { blur = false; width = 100%; height = 28px; layout = row; padding = 2px; gap = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_well_border}}"
      button (id = "viewmodel-mode-G", action = "viewmodel-mode:G", tooltip = "{{i18n.ui.move}}", style = "nc-ctrl-btn") { grow = 1; height = 100%; layout = row; align = center; justify = center; padding = 0px; borderWidth = "{{= viewmodelMode=='G' ? .5 : 0}}"; borderRadius = "{{= vars.r_sm}}"; background = "{{= viewmodelMode=='G' ? vars.t_on_solid : '#00000000'}}"; borderColor = "{{= vars.t_on_border}}"; icon (src = "transform-move") { width = 10px; height = 10px; color = "{{= viewmodelMode=='G' ? vars.d_text : vars.d_muted}}" } }
      button (id = "viewmodel-mode-R", action = "viewmodel-mode:R", tooltip = "{{i18n.ui.rotate}}", style = "nc-ctrl-btn") { grow = 1; height = 100%; layout = row; align = center; justify = center; padding = 0px; borderWidth = "{{= viewmodelMode=='R' ? .5 : 0}}"; borderRadius = "{{= vars.r_sm}}"; background = "{{= viewmodelMode=='R' ? vars.t_on_solid : '#00000000'}}"; borderColor = "{{= vars.t_on_border}}"; icon (src = "transform-rotate") { width = 10px; height = 10px; color = "{{= viewmodelMode=='R' ? vars.d_text : vars.d_muted}}" } }
      button (id = "viewmodel-mode-S", action = "viewmodel-mode:S", tooltip = "{{i18n.ui.scale}}", style = "nc-ctrl-btn") { grow = 1; height = 100%; layout = row; align = center; justify = center; padding = 0px; borderWidth = "{{= viewmodelMode=='S' ? .5 : 0}}"; borderRadius = "{{= vars.r_sm}}"; background = "{{= viewmodelMode=='S' ? vars.t_on_solid : '#00000000'}}"; borderColor = "{{= vars.t_on_border}}"; icon (src = "transform-scale") { width = 10px; height = 10px; color = "{{= viewmodelMode=='S' ? vars.d_text : vars.d_muted}}" } }
    }
    text "{{i18n.ui.transform_pointer_hint}}" (style = "nc-note") { height = 34px }
    button "{{i18n.ui.reset_hand}}" (id = "viewmodel-reset", action = "viewmodel-reset", style = "nc-ctrl-btn") { width = 100%; height = 22px }
    button "{{i18n.ui.reset_all_hands}}" (id = "viewmodel-reset-all", action = "viewmodel-reset-all", style = "nc-ctrl-btn") { width = 100%; height = 22px }
  }
}

component "editor.lowfire" {
  panel (id = "lowfire-inspector", style = "nc-sheet nc-editor-glass") {
    position = absolute; x = "{{editorInspectorX}}"; y = "{{editorInspectorY}}"; width = "{{editorInspectorWidth}}"; height = "{{editorInspectorHeight}}"; overflow = scroll; scrollbarWidth = 1.5px
    text "{{i18n.field.noRender.fire}}" (style = "nc-label") { height = 16px; fontSize = 8.2px }
    text "{{i18n.ui.drag_the_fire_down}}" (style = "nc-note", if = "fireVisible")
    text "{{i18n.ui.fire_appears_while_the_player_is_burning}}" (style = "nc-note", if = "!fireVisible") { height = 30px }
    toggle "{{i18n.ui.hide_fire}}" (id = "editor.noRender.hideFire", bind = "noRender.hideFire", visual = "compact") { height = 23px }
    slider "{{i18n.ui.fire_position}}" (id = "editor.noRender.fireOffset", bind = "noRender.fireOffset", min = "0", max = "1.5", step = ".01") { height = 31px }
  }
}

component "editor.fire-indicator" {
  layout = absolute
  rect (id = "editor-fire-drag-region", if = "fire.visible") { position = absolute; x = 20%; y = "{{= min(height-26,height*.5+fire.offsetY*height*.5)}}"; width = 60%; height = 22px; radius = "{{= vars.r_ctrl}}"; fill = "{{= alphaColor(vars.d_accent,.1)}}"; stroke = "{{= alphaColor(vars.d_accent,.75)}}"; strokeWidth = .8px }
}

component "editor.viewmodel-behavior" { let gizmo-radius = 54px; let ring-segments = 72; let axis-min-length = 3px; let hit-distance = 7px; let ring-label-angle = 45; let center-hit-radius = 6px }
component "editor.viewmodel-outline" { viewmodel-outline (name = "hover", if = "viewmodelGizmo.opened") { color = "{{= theme.accent}}" } }
component "editor.viewmodel-gizmo" {
  layout = absolute
  div (if = "viewmodelGizmo.visible") {
    position = absolute; layout = absolute; width = 100%; height = 100%
    viewmodel-gizmo (source = "viewmodelGizmo", thickness = "3.6", axis-x-color = "#E55656", axis-y-color = "#65A65A", axis-z-color = "#3478F6") { position = absolute; x = 0px; y = 0px; width = 100%; height = 100% }
    repeat (source = "viewmodelGizmo.labels", as = "axis") {
      position = absolute; layout = absolute; width = 100%; height = 100%
      text "{{axis.axis}}" { position = absolute; x = "{{= axis.x-3}}"; y = "{{= axis.y-5}}"; width = 13px; height = 10px; fontFamily = geist-mono; fontSize = 8.2px; color = "{{= axis.axis=='X' ? '#E55656' : axis.axis=='Y' ? '#65A65A' : '#3478F6'}}" }
    }
    circle (if = "viewmodelGizmo.hoverCenter") { position = absolute; x = "{{viewmodelGizmo.pivot.x}}"; y = "{{viewmodelGizmo.pivot.y}}"; anchorX = .5; anchorY = .5; width = 18px; height = 18px; fill = #FFFFFF22 }
    rect { position = absolute; x = "{{viewmodelGizmo.pivot.x}}"; y = "{{viewmodelGizmo.pivot.y}}"; anchorX = .5; anchorY = .5; width = 10px; height = 10px; radius = 5px; fill = #FFFFFF16; stroke = #FFFFFFD8; strokeWidth = 1px }
    panel (if = "{{= viewmodelGizmo.active && (len(viewmodelGizmo.axis)>0 || len(viewmodelGizmo.number)>0)}}") { position = absolute; x = "{{= viewmodelGizmo.pivot.x+12}}"; y = "{{= viewmodelGizmo.pivot.y+12}}"; width = 94px; height = 18px; padding = "0px 7px"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .6px; borderColor = "{{= vars.d_border_hi}}"; background = "{{= vars.h_surface}}"
      text "{{viewmodelGizmo.mode}} {{viewmodelGizmo.axis}}  {{viewmodelGizmo.number}}" { width = 100%; height = 100%; fontFamily = geist-mono; fontSize = 6.4px; color = "{{= vars.d_text}}" }
    }
  }
}

component "chat.hud" {
  button (id = "chat-hud-edit", action = "chat-hud-edit", tooltip = "{{= chatEditorActive ? i18n.ui.chat_hud_done : i18n.ui.chat_hud_edit}}") {
    position = absolute; right = 6px; bottom = 23px; width = "{{= min(24,max(0,width-12))}}"; height = "{{= min(24,max(0,height-29))}}"; layout = row; align = center; justify = center; padding = 0px
    background = "{{= chatEditorActive ? vars.d_accent : vars.d_surface}}"; borderRadius = "{{= vars.r_card}}"; borderWidth = .65px; borderColor = "{{= vars.d_border_hi}}"
    surfaceOpacity = 100%; backgroundOpacity = 100%; hoverScale = 1; pressScale = .95; transitionDuration = 160ms; easing = "spring-snappy"
    icon (src = "hud-layout-edit") { width = 11px; height = 11px; color = "{{= chatEditorActive ? vars.d_on_accent : vars.d_text}}" }
  }
}
