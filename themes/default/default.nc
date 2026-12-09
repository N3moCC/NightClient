state {
  search = ""; expanded = false; onlyEnabled = false; sidebarCollapsed = false; settingsSection = "appearance"
  scriptsOpen = false; profileCreateOpen = false
  profileSearch = ""; profileRenameTarget = ""; profileRenameDraft = ""
  keybindSearch = ""; keybindFilter = "all"
  waypointManager = ""; waypointDraftId = ""; waypointDraftName = ""; waypointDraftX = ""; waypointDraftY = ""; waypointDraftZ = ""; waypointDraftColor = "#BBF7D0FF"; waypointDraftDimension = "minecraft:overworld"; waypointScope = "world"; waypointDeleteConfirm = false
  accountManager = ""; accountSearch = ""; accountSelectedId = ""; accountDraftId = ""; accountDraftName = ""; accountDraftNote = ""; accountDraftSkin = ""
  cosmeticsTab = "capes"; cosmeticsCapeFilter = "all"; cosmeticsCapeQuery = ""; cosmeticsNickDraft = ""; cosmeticsCapePathDraft = ""; cosmeticsSkinPathDraft = ""; cosmeticsWeaponPathDraft = ""; cosmeticsArmorPathDraft = ""; cosmeticsSpherePathDraft = ""
}

style element menu {
  let m-w = "min(668,viewportWidth-20)"
  let m-h = "viewportHeight>=440 ? min(418,viewportHeight-72) : viewportHeight-16"
  let m-compact = "vars.m_w < (hwhelper.enabled && hwhelper.events.enabled ? 608 : 548)"
  let m-tiny = "vars.m_w<440"
  let m-mod-page = "page!='settings' && page!='cosmetics' && page!='waypoints' && page!='events' && page!='music'"
  let m-bar-h = "38"
  let m-gap = "8"
  let m-hdr-h = "38"
  let m-prefix = "page=='all' ? 'all-' : page=='player' ? 'player-' : page=='hud' ? 'hud-' : ''"
  viewportMinWidth = 320px; viewportMinHeight = 240px
  position = absolute; x = 50%; y = 50%; anchorX = .5; anchorY = .5
  width = "{{= vars.m_w}}"; height = "{{= vars.m_h}}"; layout = absolute; padding = 0px; overflow = visible
  blur = false; background = #00000000; tintOpacity = -1; borderWidth = 0px
  fontFamily = studio-sans; fontSize = 8px; color = "{{= vars.d_text}}"
  enterScale = .975; enterOpacity = 0%; enterOffsetY = 7px; enterDuration = 230ms; exitDuration = 150ms
  transitionDuration = 200ms; easing = "spring-snappy"; animateLayout = false; pressScale = 1
}

style element panel { blur = false; layout = column; padding = 0px; gap = 0px; background = #00000000; borderWidth = 0px; borderRadius = "{{= vars.r_card}}"; enterOpacity = 100%; enterOffsetY = 0px; animateLayout = false }
style element rect { enterOpacity = 100%; enterOffsetY = 0px; enterScale = 1; enterDuration = 0ms; exitDuration = 0ms; animateLayout = false }
style element circle { enterOpacity = 100%; enterOffsetY = 0px; enterScale = 1; enterDuration = 0ms; exitDuration = 0ms; animateLayout = false }
style element row { blur = false; enterOpacity = 100%; enterOffsetY = 0px; enterScale = 1; exitDuration = 0ms }
style element column { blur = false }
style element text { blur = false; padding = 0px; fontFamily = studio-sans; fontSize = 7.4px; color = "{{= vars.d_text}}"; textOverflow = ellipsis; enterOpacity = 100%; enterOffsetY = 0px; enterScale = 1; enterDuration = 0ms; exitDuration = 0ms; animateLayout = false }
style element icon { color = "{{= vars.d_subtle}}"; strokeWidth = 1.55px; enterOpacity = 100%; enterOffsetY = 0px; enterScale = 1; enterDuration = 0ms; exitDuration = 0ms; animateLayout = false }
style element button {
  blur = false; height = 24px; padding = "0px 8px"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = 0px
  background = #00000000; color = "{{= vars.d_text}}"; fontFamily = studio-sans; fontSize = 7.4px; textAlign = left
  enterOpacity = 100%; enterOffsetY = 0px; hoverScale = 1; pressScale = .98; animateLayout = false
  transitionDuration = 160ms; easing = "spring-snappy"
}
style element input {
  blur = false; height = 24px; width = 100%; padding = "0px 8px"; fontSize = 7.2px; color = "{{= vars.d_text}}"
  background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_pill_border}}"
  enterOpacity = 100%; enterOffsetY = 0px; animateLayout = false
  focus { borderColor = "{{= alphaColor(vars.d_accent,.65)}}"; background = "{{= vars.d_raised}}" }
}
style element toggle { blur = false; height = 24px; padding = 0px; borderWidth = 0px; fontSize = 7.2px; color = "{{= vars.d_text}}"; enterOpacity = 100%; enterOffsetY = 0px }
style element slider { blur = false; height = 32px; padding = 0px; borderWidth = 0px; fontSize = 7.0px; color = "{{= vars.d_text}}"; enterOpacity = 100%; enterOffsetY = 0px }
style element choice { blur = false; height = 24px; padding = 0px; borderWidth = 0px; fontSize = 7.0px; color = "{{= vars.d_text}}"; enterOpacity = 100%; enterOffsetY = 0px }
style element color { blur = false; height = 24px; padding = 0px; borderWidth = 0px; fontSize = 7.1px; color = "{{= vars.d_text}}"; enterOpacity = 100%; enterOffsetY = 0px }
style element pixel-grid { blur = false; height = 105px; width = 105px; borderWidth = 0px; pressScale = 1 }

style class nc-ws-tab {
  height = 26px; layout = absolute; padding = 0px
  borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth}}"; pressScale = .975
  transitionDuration = 170ms; easing = "spring-snappy"; animateValue = true
  hover { background = "{{= vars.t_off}}" }
}
style class nc-cat-pill {
  height = 22px; layout = absolute; padding = 0px
  borderRadius = "{{= vars.r_pill}}"; borderWidth = "{{= theme.borderWidth}}"; pressScale = .975
  transitionDuration = 170ms; easing = "spring-snappy"; animateValue = true
  hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
}
style class nc-top-icon {
  width = 26px; height = 26px; padding = 0px; layout = row; align = center; justify = center
  borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth}}"; borderColor = "{{= vars.d_well_border}}"; background = "{{= vars.t_off}}"
  pressScale = .95; transitionDuration = 160ms; easing = "spring-snappy"
  hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
}

style class nc-scroll {
  layoutReflow = true; position = absolute; x = 0px; y = "{{= vars.m_hdr_h}}"; width = 100%; height = "{{= max(0,boxHeight-vars.m_hdr_h)}}"
  layout = column; padding = "10px 13px 14px 13px"; gap = 8px; overflow = scroll; scrollbarWidth = 2.5px
  scrollStep = 34px; scrollDuration = 150ms; easing = "cubic-out"
  animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 150ms; exitDuration = 0ms
  transitionDuration = 170ms; animateLayout = false
}
style class nc-drawer {
  width = 100%; layout = column; padding = "8px 9px 9px 9px"; gap = 6px
  background = #00000000
  radiusTopLeft = 0px; radiusTopRight = 0px; radiusBottomLeft = "{{= vars.r_card}}"; radiusBottomRight = "{{= vars.r_card}}"
  borderWidth = 0px
  animateEnter = true; enterOpacity = 0%; enterOffsetY = -3px; enterDuration = 190ms; exitDuration = 150ms
  transitionDuration = 200ms; easing = "spring-gentle"; animateLayout = true
}
style class nc-controls { width = 100%; layout = grid; columns = 1; gap = 6px; padding = 0px; animationStagger = 0ms }
style class nc-sub { width = 100%; layout = column; gap = 6px; padding = "7px 8px"; background = "{{= vars.d_well}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_well_border}}"; borderRadius = "{{= vars.r_ctrl}}" }
style class nc-section { height = 14px; fontSize = 6.7px; fontFamily = studio-sans-medium; color = "{{= vars.d_muted}}" }
style class nc-caption { height = 9px; fontSize = 6.3px; color = "{{= vars.d_muted}}" }
style class nc-actions { width = 100%; height = 24px; layout = row; align = center; gap = 5px; padding = 0px }
style class nc-btn {
  height = 24px; grow = 1; layout = row; align = center; justify = center; gap = 5px; textAlign = center
  fontSize = 6.9px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}"
  background = "{{= vars.d_pill_bg}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_pill_border}}"; borderRadius = "{{= vars.r_ctrl}}"
  transitionDuration = 160ms; easing = "spring-snappy"
  hover { background = "{{= vars.d_pill_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
  active { background = "{{= vars.d_pill_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
}
style class nc-btn-primary {
  background = "{{= vars.d_accent}}"; color = "{{= vars.d_on_accent}}"; borderWidth = 0px
  hover { background = "{{= lerpColor(vars.d_accent,vars.d_surface,.12)}}" }
  active { background = "{{= lerpColor(vars.d_accent,vars.d_surface,.18)}}" }
}
style class nc-icon-btn {
  width = 24px; height = 24px; padding = 0px; layout = row; justify = center; align = center
  borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_pill_border}}"; background = "{{= vars.d_pill_bg}}"
  hover { background = "{{= vars.d_pill_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
  active { background = "{{= vars.d_pill_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
}
style class nc-bind-row {
  width = 100%; height = 24px; layout = row; align = center; padding = "0px 8px"; gap = 6px
  background = "{{= vars.t_off}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_well_border}}"; borderRadius = "{{= vars.r_ctrl}}"
  hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
}
style class nc-keycap {
  minWidth = 32px; maxWidth = 54%; height = 16px; padding = "0px 6px"
  fontFamily = geist-mono; fontSize = 5.9px; textAlign = center
  background = "{{= vars.d_well}}"; borderColor = "{{= vars.d_well_border}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderRadius = "{{= vars.r_sm}}"; color = "{{= vars.d_subtle}}"
}
style class nc-menu-key {
  width = "{{= min(max(42,boxWidth*.5),max(42,textWidth(menuBindingLabel,6.2,'geist-mono')+14))}}"
  height = 18px; padding = "0px 6px"; fontFamily = geist-mono; fontSize = 6.2px; textAlign = center
  background = "{{= vars.d_well}}"; borderColor = "{{= vars.d_border_hi}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderRadius = "{{= vars.r_sm}}"; color = "{{= vars.d_text}}"
}
style class nc-binding {
  width = 100%; height = 32px; layout = row; align = center; padding = "0px 10px"; gap = 8px
  background = "{{= vars.t_off}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_well_border}}"; borderRadius = "{{= vars.r_card}}"
  hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
}
style class nc-card { width = 100%; layout = column; gap = 7px; padding = "10px"; background = "{{= vars.d_card}}"; borderRadius = "{{= vars.r_card}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_well_border}}" }
style class nc-seg-tab { grow = 1; height = 100%; padding = 0px; textAlign = center; fontFamily = studio-sans-medium; fontSize = 6.7px; borderRadius = "{{= vars.r_sm}}"; animateValue = true; transitionDuration = 160ms; easing = "spring-snappy" }
style class nc-seg-tab-abs {
  position = absolute; y = 2px; height = 20px; padding = "0px 3px"; textAlign = center
  fontFamily = studio-sans-medium; fontSize = 6.5px; borderRadius = "{{= vars.r_sm}}"; borderWidth = 0px
  background = #00000000; pressScale = .975; animateValue = true; transitionDuration = 160ms; easing = "spring-snappy"
  hover { background = #00000000 }
  active { background = #00000000 }
}
style class nc-card-head { width = 100%; height = 16px; layout = row; align = center; gap = 6px; padding = 0px }
style class nc-card-title { grow = 1; height = 100%; fontFamily = studio-sans-medium; fontSize = 7.6px; color = "{{= vars.d_text}}" }
style class nc-divider { width = 100%; height = .55px; fill = "{{= vars.d_border}}" }
style class nc-theme-card {
  grow = 1; layout = absolute; padding = 0px; borderRadius = "{{= vars.r_ctrl}}"
  background = "{{= vars.t_off}}"; pressScale = .98; animateValue = true; transitionDuration = 170ms; easing = "spring-snappy"
  hover { background = "{{= vars.t_off_hover}}" }
}
style class nc-palette-chip {
  grow = 1; height = 21px; layout = row; align = center; justify = center; gap = 4px; padding = "0px 5px"
  borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.84}}"; pressScale = .97; transitionDuration = 150ms; easing = "spring-snappy"
}
style class nc-color-tile {
  width = 100%; height = 26px; layout = row; align = center; padding = "0px 7px"
  background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.78}}"; borderColor = "{{= vars.d_border}}"
}
style class nc-setting-row { width = 100%; height = 32px; layout = row; align = center; gap = 8px; padding = 0px }
style class nc-setting-icon {
  width = 22px; height = 22px; layout = row; align = center; justify = center; padding = 0px
  background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_sm}}"; borderWidth = "{{= theme.borderWidth*.78}}"; borderColor = "{{= vars.d_border}}"
}
style class nc-scale-pill {
  grow = 1; height = 18px; padding = "0px 4px"; fontSize = 5.9px; fontFamily = geist-mono; textAlign = center
  borderRadius = "{{= vars.r_sm}}"; borderWidth = "{{= theme.borderWidth*.78}}"; pressScale = .97; transitionDuration = 150ms; easing = "spring-snappy"
}
style class nc-kb-card {
  width = 100%; height = 36px; layout = row; align = center; gap = 4px; padding = "0px 6px"
  background = "{{= vars.d_raised}}"; borderRadius = "{{= vars.r_card}}"; borderWidth = "{{= theme.borderWidth*.92}}"
  borderColor = "{{= vars.d_border}}"; transitionDuration = 160ms; easing = "spring-snappy"
}
style class nc-profile-card {
  width = 100%; layout = column; gap = 6px; padding = "9px"
  background = "{{= vars.d_raised}}"; borderRadius = "{{= vars.r_card}}"; borderWidth = "{{= theme.borderWidth}}"; borderColor = "{{= vars.d_border}}"
  animateEnter = true; enterOpacity = 0%; enterOffsetY = 4px; enterDuration = 190ms; transitionDuration = 170ms; easing = "spring-snappy"
}
style class nc-badge { minWidth = 24px; height = 14px; padding = "0px 6px"; fontSize = 5.6px; fontFamily = geist-mono; textAlign = center; borderRadius = "{{= vars.r_sm}}" }

style class nc-pill { grow = 1; height = 21px; padding = "0px 6px"; fontSize = 6.5px; textAlign = center; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_pill_border}}"; background = "{{= vars.d_pill_bg}}" }
style class nc-filter { grow = 1; height = 18px; padding = "0px 3px"; fontSize = 6.1px; textAlign = center; borderRadius = "{{= vars.r_sm}}"; borderWidth = 0px; background = #00000000 }
style class nc-cape-grid { width = 100%; layout = grid; columns = 2; min-cell-width = 92px; gap = 6px; padding = 0px; animationStagger = 0ms }
style class nc-cape-card { width = 100%; height = 46px; layout = absolute; padding = 0px; borderRadius = "{{= vars.r_card}}"; borderWidth = "{{= theme.borderWidth*.92}}"; background = "{{= vars.d_raised}}"; pressScale = .985; animateLayout = false; hover { background = "{{= vars.d_raised_hi}}" } }
style class nc-mini-icon { width = 19px; height = 19px; padding = 0px; borderRadius = "{{= vars.r_sm}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_pill_border}}"; background = "{{= vars.d_pill_bg}}"; layout = row; align = center; justify = center }
style class nc-swatch { width = 18px; height = 18px; padding = 0px; borderRadius = "{{= vars.r_sm}}"; borderWidth = "{{= theme.borderWidth*1.1}}"; borderColor = "{{= vars.d_border_hi}}"; pressScale = .92 }

style class nc-modal {
  position = overlay; x = 50%; y = 50%; anchorX = .5; anchorY = .5; width = 284px; maxWidth = 92%; height = auto; maxHeight = 88%
  layout = column; padding = 13px; gap = 9px; blur = false
  background = "{{= setAlphaColor(vars.d_surface,1)}}"; backgroundOpacity = 100%; surfaceOpacity = "{{= theme.surfaceOpacity}}"; tintOpacity = -1
  borderColor = "{{= vars.d_border_hi}}"; borderWidth = "{{= min(2.4,theme.borderWidth*1.16)}}"; borderRadius = "{{= vars.r_outer}}"; zIndex = 60
  animateEnter = true; enterOpacity = 0%; enterOffsetY = 6px; enterDuration = 210ms; transitionDuration = 200ms; easing = "spring-snappy"; animateLayout = true
}
style class nc-modal-head { width = 100%; height = 22px; layout = row; align = center; gap = 7px }
style class nc-modal-title { height = 100%; grow = 1; fontSize = 8.8px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
style class nc-scrim { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; background = #00000072; borderWidth = 0px; borderRadius = "{{= vars.r_outer}}"; zIndex = 80 }
style class nc-wp-modal {
  position = absolute; x = 50%; y = 50%; anchorX = .5; anchorY = .5; layout = column; padding = 13px; gap = 8px
  blur = "{{= waypointStandalone ? theme.effects.backgroundBlur : false}}"; background = "{{= setAlphaColor(vars.d_surface,1)}}"; backgroundOpacity = 100%; surfaceOpacity = "{{= theme.surfaceOpacity}}"; tintOpacity = -1
  borderWidth = "{{= min(2.4,theme.borderWidth*1.16)}}"; borderColor = "{{= vars.d_border_hi}}"; borderRadius = "{{= vars.r_outer}}"; zIndex = 81
  enterOpacity = 0%; enterOffsetY = 6px; enterDuration = 210ms; easing = "spring-snappy"; animateLayout = true
}
style class nc-wp-close { width = 22px; height = 22px; padding = 0px; borderWidth = 0px; borderRadius = "{{= vars.r_ctrl}}"; layout = row; align = center; justify = center }
style class nc-wp-scroll { height = 0px; grow = 1; layout = column; gap = 5px; padding = 0px; overflow = scroll; scrollbarWidth = 2px; scrollStep = 30px; scrollDuration = 180ms }
style class nc-wp-row { layout = row; height = 38px; width = 100%; align = center; gap = 7px; padding = "0px 8px"; background = "{{= vars.d_raised}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_border}}"; borderRadius = "{{= vars.r_card}}" }
style class nc-wp-swatch { width = 4px; height = 18px; radius = 2px }
style class nc-wp-copy { layout = column; grow = 1; height = 100%; justify = center; gap = 2.5px; overflow = hidden }
style class nc-wp-name { height = 9.5px; fontSize = 7.4px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
style class nc-wp-meta { height = 7.5px; fontFamily = geist-mono; fontSize = 5.6px; color = "{{= vars.d_muted}}" }
style class nc-wp-icon { width = 22px; height = 22px; padding = 0px; borderWidth = "{{= theme.borderWidth*.78}}"; borderColor = "{{= vars.d_border}}"; borderRadius = "{{= vars.r_ctrl}}"; background = "{{= vars.d_pill_bg}}"; layout = row; align = center; justify = center }
style class nc-wp-footer { layout = row; height = 24px; width = 100%; gap = 6px; padding = 0px }
style class nc-wp-form { layout = column; width = 100%; height = 0px; grow = 1; gap = 8px; padding = 0px; overflow = scroll; scrollbarWidth = 0px }
style class nc-wp-field { layout = column; width = 100%; gap = 3px; padding = 0px }
style class nc-wp-label { height = 9px; fontSize = 6.4px; color = "{{= vars.d_muted}}" }
style class nc-wp-color-row { layout = row; width = 100%; height = 24px; align = center; gap = 7px }
style class nc-wp-color { width = 18px; height = 18px; radius = "{{= vars.r_sm}}" }
style class nc-wp-world-bar { layout = row; width = 100%; height = 22px; align = center; gap = 5px; padding = "0px 2px" }
style class nc-wp-scope-tabs { layout = row; width = 132px; height = 21px; gap = 2px; padding = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_border}}" }
style class nc-wp-scope-tab { grow = 1; height = 17px; padding = "0px 4px"; fontSize = 6.2px; textAlign = center; borderRadius = "{{= vars.r_sm}}"; borderWidth = 0px }

style class nc-acc-scrim { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; background = #00000072; borderWidth = 0px; borderRadius = "{{= vars.r_outer}}"; zIndex = 84 }
style class nc-acc-modal {
  position = absolute; x = 50%; y = 50%; anchorX = .5; anchorY = .5; layout = column; padding = 13px; gap = 7px
  blur = "{{= accountStandalone ? theme.effects.backgroundBlur : false}}"; background = "{{= setAlphaColor(vars.d_surface,1)}}"; backgroundOpacity = 100%; surfaceOpacity = "{{= theme.surfaceOpacity}}"; tintOpacity = -1
  borderWidth = "{{= min(2.4,theme.borderWidth*1.16)}}"; borderColor = "{{= vars.d_border_hi}}"; borderRadius = "{{= vars.r_outer}}"; zIndex = 85
  enterOpacity = 0%; enterOffsetY = 6px; enterDuration = 210ms; easing = "spring-snappy"; animateLayout = true
}
style class nc-acc-mode-tabs { layout = row; width = 80px; height = 20px; gap = 2px; padding = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_border}}" }
style class nc-acc-mode-tab { grow = 1; height = 16px; padding = "0px 3px"; fontSize = 6px; textAlign = center; borderRadius = "{{= vars.r_sm}}"; borderWidth = 0px }
style class nc-acc-stage { width = 148px; height = 100%; layout = column; padding = 8px; gap = 5px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_card}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_well_border}}" }
style class nc-acc-row { layout = row; height = 34px; width = 100%; align = center; gap = 7px; padding = "0px 7px"; background = "{{= vars.d_raised}}"; borderWidth = "{{= theme.borderWidth*.84}}"; borderColor = "{{= vars.d_border}}"; borderRadius = "{{= vars.r_card}}"; pressScale = .99 }
style class nc-acc-face-frame { width = 20px; height = 20px; padding = 0px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_sm}}"; borderWidth = "{{= theme.borderWidth*.78}}"; borderColor = "{{= vars.d_border}}"; layout = absolute }
style class nc-acc-face { position = absolute; x = 2px; y = 2px; width = 16px; height = 16px }
style class nc-acc-pill { height = 13px; padding = "0px 5px"; fontSize = 5.6px; textAlign = center; borderRadius = "{{= vars.r_sm}}" }
style class nc-acc-icon { width = 20px; height = 20px; padding = 0px; borderWidth = "{{= theme.borderWidth*.78}}"; borderColor = "{{= vars.d_border}}"; borderRadius = "{{= vars.r_sm}}"; background = "{{= vars.d_pill_bg}}"; layout = row; align = center; justify = center }

menu (id = "menu") {
  // Compact Floating Music HUD Pill above topbar (1:1 with reference .hud-music-pill!)
  panel (id = "music-sidebar-mini", if = "{{= musicSidebarMiniVisible && page!='music' && !vars.m_compact && (viewportHeight-vars.m_h)>=54}}") {
    position = absolute; x = 50%; anchorX = .5; y = -27px; width = 168px; height = 21px; zIndex = 20
    layout = absolute; padding = 0px; background = #00000000; borderWidth = 0px; exitDuration = 0ms
  }

  // 1. Detached Top Command Bar (1:1 with reference .cmd-bar)
  panel (id = "topbar") {
    let srch-open = "searchFocused || len(ui.search)>0"
    let r-hud-w = "vars.m_tiny ? 22 : vars.m_w<560 ? 26 : 48"
    let r-srch-w = "vars.m_tiny ? 56 : vars.m_compact ? (vars.srch_open ? 108 : 80) : (vars.srch_open ? ((hwhelper.enabled && hwhelper.events.enabled && vars.m_w<656) ? 132 : 148) : ((hwhelper.enabled && hwhelper.events.enabled && vars.m_w<656) ? 100 : 108))"
    position = absolute; x = 0px; y = 0px; width = 100%; height = "{{= vars.m_bar_h}}"; layout = absolute; padding = 0px; overflow = hidden
    blur = "{{= theme.effects.backgroundBlur}}"
    background = "{{= setAlphaColor(vars.d_bg,1)}}"; backgroundOpacity = 100%; surfaceOpacity = "{{= theme.surfaceOpacity}}"; tintOpacity = -1
    borderRadius = "{{= vars.r_bar}}"; borderWidth = "{{= min(2.4,theme.borderWidth*1.16)}}"; borderColor = "{{= vars.d_border}}"

    // Brand mark (id="sidebar-toggle" preserved as holiday hat anchor; clicks return to Modules)
    button (id = "sidebar-toggle", action = "page:all", tooltip = "NightClient") {
      position = absolute; x = "{{= vars.m_tiny ? 4 : 6}}"; y = 6px
      width = "{{= vars.m_tiny ? 22 : 76}}"; height = 26px; layout = row; align = center; justify = "{{= vars.m_tiny ? 'center' : 'start'}}"; gap = 5.5px; padding = "{{= vars.m_tiny ? '0px' : '0px 6px'}}"
      borderRadius = "{{= vars.r_ctrl}}"; borderWidth = 0px; background = #00000000; pressScale = .97
      hover { background = "{{= vars.t_off}}" }
      icon (src = "nightclient-mark") { width = 13.5px; height = 13.5px; color = "{{= vars.d_text}}" }
      text "NightClient" (if = "{{= !vars.m_tiny}}") { height = 100%; fontFamily = studio-sans-medium; fontSize = 8.2px; color = "{{= vars.d_text}}" }
    }

    // Vertical hairline separator
    rect { position = absolute; x = "{{= vars.m_tiny ? 28.5 : 85}}"; y = 11px; width = .65px; height = 16px; fill = "{{= vars.d_hairline}}" }

    // Workspace Nav Tabs: Модули · Косметика · Музыка • · Мир
    row (id = "navigation") {
      layoutReflow = true
      position = absolute; x = "{{= vars.m_tiny ? 32 : 92}}"; y = 6px
      width = "{{= max(0,boxWidth - (vars.m_tiny ? 32 : 94) - ((vars.m_tiny ? 84 : 110) + vars.r_hud_w + vars.r_srch_w))}}"; height = 26px
      layout = row; align = center; gap = "{{= vars.m_tiny ? 1.5 : 2.5}}"; padding = 0px; overflow = hidden
      animateLayout = true; transitionDuration = 220ms; easing = "cubic-bezier(0.22, 1, 0.36, 1)"

      button (id = "ws-modules", action = "page:all", style = "nc-ws-tab", tooltip = "{{i18n.ui.modules_tab}}") {
        width = "{{= vars.m_tiny ? 22 : vars.m_compact ? 26 : max(50,textWidth(i18n.ui.modules_tab,7.4,'studio-sans-medium')+22)}}"
        background = "{{= vars.m_mod_page ? vars.t_on_solid : '#00000000'}}"
        borderColor = "{{= vars.m_mod_page ? vars.t_on_border : '#00000000'}}"
        hover { background = "{{= vars.m_mod_page ? vars.t_on_solid : vars.t_off}}" }
        row { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; layout = row; align = center; justify = center; gap = 5px; padding = 0px
          icon (src = "grid") { width = 9.5px; height = 9.5px; color = "{{= vars.m_mod_page ? vars.d_text : vars.d_muted}}" }
          text "{{i18n.ui.modules_tab}}" (if = "{{= !vars.m_compact}}") { height = 100%; fontFamily = studio-sans-medium; fontSize = 7.4px; color = "{{= vars.m_mod_page ? vars.d_text : vars.d_muted}}" }
        }
      }

      button (id = "ws-cosmetics", action = "cosmetics-open", style = "nc-ws-tab", tooltip = "{{i18n.ui.cosmetics}}") {
        width = "{{= vars.m_tiny ? 22 : vars.m_compact ? 26 : max(54,textWidth(i18n.ui.cosmetics,7.4,'studio-sans-medium')+22)}}"
        background = "{{= page=='cosmetics' ? vars.t_on_solid : '#00000000'}}"
        borderColor = "{{= page=='cosmetics' ? vars.t_on_border : '#00000000'}}"
        hover { background = "{{= page=='cosmetics' ? vars.t_on_solid : vars.t_off}}" }
        row { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; layout = row; align = center; justify = center; gap = 5px; padding = 0px
          icon (src = "wavy-capes") { width = 9.5px; height = 9.5px; color = "{{= page=='cosmetics' ? vars.d_text : vars.d_muted}}" }
          text "{{i18n.ui.cosmetics}}" (if = "{{= !vars.m_compact}}") { height = 100%; fontFamily = studio-sans-medium; fontSize = 7.4px; color = "{{= page=='cosmetics' ? vars.d_text : vars.d_muted}}" }
        }
      }

      button (id = "nav-music", if = "musicTabVisible", action = "page:music", style = "nc-ws-tab", tooltip = "{{i18n.music.tab}}") {
        width = "{{= vars.m_tiny ? 22 : vars.m_compact ? 26 : max(52,textWidth(i18n.music.tab,7.4,'studio-sans-medium')+28)}}"
        background = "{{= page=='music' ? vars.t_on_solid : '#00000000'}}"
        borderColor = "{{= page=='music' ? vars.t_on_border : '#00000000'}}"
        hover { background = "{{= page=='music' ? vars.t_on_solid : vars.t_off}}" }
        row { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; layout = row; align = center; justify = center; gap = 5px; padding = 0px
          icon (src = "music") { width = 9.5px; height = 9.5px; color = "{{= page=='music' ? vars.d_text : vars.d_muted}}" }
          text "{{i18n.music.tab}}" (if = "{{= !vars.m_compact}}") { height = 100%; fontFamily = studio-sans-medium; fontSize = 7.4px; color = "{{= page=='music' ? vars.d_text : vars.d_muted}}" }
          circle (if = "{{= !vars.m_compact}}") { width = 4.2px; height = 4.2px; fill = "{{= vars.d_pos}}" }
        }
      }

      button (id = "nav-waypoints", action = "page:waypoints", style = "nc-ws-tab", tooltip = "{{i18n.module.waypoints.label}}") {
        width = "{{= vars.m_tiny ? 22 : vars.m_compact ? 26 : max(42,textWidth(i18n.ui.world,7.4,'studio-sans-medium')+20)}}"
        background = "{{= page=='waypoints' ? vars.t_on_solid : '#00000000'}}"
        borderColor = "{{= page=='waypoints' ? vars.t_on_border : '#00000000'}}"
        hover { background = "{{= page=='waypoints' ? vars.t_on_solid : vars.t_off}}" }
        row { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; layout = row; align = center; justify = center; gap = 5px; padding = 0px
          icon (src = "coordinates") { width = 9.5px; height = 9.5px; color = "{{= page=='waypoints' ? vars.d_text : vars.d_muted}}" }
          text "{{i18n.ui.world}}" (if = "{{= !vars.m_compact}}") { height = 100%; fontFamily = studio-sans-medium; fontSize = 7.4px; color = "{{= page=='waypoints' ? vars.d_text : vars.d_muted}}" }
        }
      }

      button (id = "nav-events", if = "{{= hwhelper.enabled && hwhelper.events.enabled}}", action = "page:events", style = "nc-ws-tab", tooltip = "{{i18n.hwEvents.title}}") {
        width = "{{= vars.m_tiny ? 22 : vars.m_compact ? 26 : max(48,textWidth(i18n.hwEvents.tab,7.1,'studio-sans-medium')+20)}}"
        background = "{{= page=='events' ? vars.t_on_solid : '#00000000'}}"
        borderColor = "{{= page=='events' ? vars.t_on_border : '#00000000'}}"
        hover { background = "{{= page=='events' ? vars.t_on_solid : vars.t_off}}" }
        row { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; layout = row; align = center; justify = center; gap = 5px; padding = 0px
          icon (src = "events") { width = 9.5px; height = 9.5px; color = "{{= page=='events' ? vars.d_text : vars.d_muted}}" }
          text "{{i18n.hwEvents.tab}}" (if = "{{= !vars.m_compact}}") { height = 100%; fontFamily = studio-sans-medium; fontSize = 7.1px; color = "{{= page=='events' ? vars.d_text : vars.d_muted}}" }
        }
      }
    }

    // Right Command Group: [Animated Search] [HUD] [Theme] [Settings] [Skin Avatar]
    panel (id = "search-wrap") {
      layoutReflow = true
      position = absolute; right = "{{= (vars.m_tiny ? 83 : 105) + vars.r_hud_w}}"; y = 6px
      width = "{{= vars.r_srch_w}}"; height = 26px; layout = absolute; overflow = hidden
      background = "{{= vars.d_well}}"
      borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth}}"
      borderColor = "{{= searchFocused ? vars.d_border_hi : len(ui.search)>0 ? vars.t_ring : vars.d_well_border}}"
      hover { borderColor = "{{= searchFocused ? vars.d_border_hi : vars.d_border}}" }
      animateLayout = true; animateValue = true; transitionDuration = 220ms; easing = "cubic-bezier(0.22, 1, 0.36, 1)"
      input (id = "module-search", bind = "ui.search", placeholder = "{{i18n.ui.search_short}}", maxlength = "96", search-input = "true", search-pages = "all features camera world player hud", search-page = "all") {
        position = absolute; x = 0px; y = 0px; width = 100%; height = 26px
        padding = "{{= len(ui.search)>0 ? '0px 21px 0px 22px' : '0px 8px 0px 22px'}}"
        borderRadius = "{{= vars.r_ctrl}}"; fontSize = 6.9px
        background = #00000000; borderWidth = 0px; borderColor = #00000000
        focus { background = #00000000; borderColor = #00000000 }
      }
      icon (src = "search") {
        position = absolute; x = 7.5px; y = 8.5px; width = 9px; height = 9px
        color = "{{= vars.srch_open ? vars.d_text : vars.d_muted}}"
        animateValue = true; transitionDuration = 180ms
      }
      button (id = "search-clear", if = "{{= len(ui.search)>0}}", action = "ui-set:search:") {
        position = absolute; right = 4px; y = 5px; width = 16px; height = 16px; padding = 0px; borderRadius = "{{= vars.r_sm}}"
        layout = row; align = center; justify = center
        animateEnter = true; enterOpacity = 0%; enterScale = .82; enterOffsetY = 0px; enterDuration = 150ms
        hover { background = "{{= vars.t_off_hover}}" }
        icon (src = "close") { width = 7px; height = 7px; color = "{{= vars.d_subtle}}" }
      }
    }

    button (id = "edit-hud", action = "editor-open", tooltip = "{{i18n.ui.hud_editor}}") {
      position = absolute; right = "{{= vars.m_tiny ? 80 : 100}}"; y = 6px
      width = "{{= vars.r_hud_w}}"; height = 26px; padding = 0px
      layout = row; align = center; justify = center; gap = 4.5px
      borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth}}"; borderColor = "{{= vars.d_well_border}}"; background = "{{= vars.t_off}}"
      pressScale = .96; transitionDuration = 160ms; easing = "spring-snappy"
      hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
      icon (src = "hud-layout-edit") { width = 10px; height = 10px; color = "{{= vars.d_subtle}}" }
      text "{{i18n.ui.hud_short}}" (if = "{{= vars.m_w>=560}}") { height = 100%; fontFamily = studio-sans-medium; fontSize = 6.9px; color = "{{= vars.d_subtle}}" }
    }

    button (id = "quick-theme-toggle", action = "theme-mode-toggle", style = "nc-top-icon", tooltip = "{{i18n.ui.quick_theme_toggle}}") {
      position = absolute; right = "{{= vars.m_tiny ? 55 : 69}}"; y = 6px; width = "{{= vars.m_tiny ? 22 : 26}}"
      icon (src = "{{= vars.is_light ? 'glow' : 'custom-sky'}}") { width = 10.5px; height = 10.5px; color = "{{= vars.d_subtle}}" }
    }

    button (id = "nav-settings", action = "page:settings", style = "nc-top-icon", tooltip = "{{i18n.ui.settings}}") {
      position = absolute; right = "{{= vars.m_tiny ? 30 : 38}}"; y = 6px; width = "{{= vars.m_tiny ? 22 : 26}}"
      background = "{{= page=='settings' ? vars.t_on_solid : vars.t_off}}"
      borderColor = "{{= page=='settings' ? vars.t_ring : vars.d_well_border}}"
      icon (src = "sliders") { width = 10.5px; height = 10.5px; color = "{{= page=='settings' ? vars.d_text : vars.d_subtle}}" }
    }

    // Far-right edge-to-edge player skin avatar button
    button (id = "local-profile", action = "cosmetics-open", secondary-action = "account-manager-open", tooltip = "{{i18n.ui.cosmetics}}") {
      position = absolute; right = "{{= vars.m_tiny ? 5 : 6}}"; y = 6.5px; width = "{{= vars.m_tiny ? 22 : 25}}"; height = 25px; layout = absolute; padding = 0px
      borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= min(2.4,theme.borderWidth*1.16)}}"
      borderColor = "{{= page=='cosmetics' ? vars.t_ring : vars.d_border_hi}}"
      background = "{{= vars.t_off}}"; pressScale = .95
      hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.t_ring}}" }
      entity-head (id = "local-player-head", source = "localPlayerData") { position = absolute; x = .65px; y = .65px; width = "{{= max(0,boxWidth-1.3)}}"; height = "{{= max(0,boxHeight-1.3)}}"; radius = "{{= max(0,vars.r_ctrl-.65)}}" }
    }
  }

  // 2. Detached Main Stage (1:1 with reference .main-stage, 8px floating gap!)
  panel (id = "main-sheet") {
    layoutReflow = true
    position = absolute; x = 0px; y = "{{= vars.m_bar_h + vars.m_gap}}"
    width = 100%; height = "{{= max(0,vars.m_h - vars.m_bar_h - vars.m_gap)}}"
    layout = absolute; overflow = hidden
    blur = "{{= theme.effects.backgroundBlur}}"
    background = "{{= setAlphaColor(vars.d_surface,1)}}"; backgroundOpacity = 100%; surfaceOpacity = "{{= theme.surfaceOpacity}}"; tintOpacity = -1
    borderWidth = "{{= min(2.4,theme.borderWidth*1.16)}}"; borderColor = "{{= vars.d_border}}"
    borderRadius = "{{= vars.r_win}}"
    animateLayout = true; transitionDuration = 190ms; easing = "spring-snappy"

    panel (id = "menu-header") {
      layoutReflow = true; position = absolute; x = 0px; y = 0px; width = 100%; height = "{{= vars.m_hdr_h}}"; layout = absolute; padding = 0px
      animateLayout = true; transitionDuration = 180ms; easing = "spring-snappy"

      // Module Sub-Bar: Visually Separated Category Pills (NO counters!) + Active Filter + Profile Pill
      row (id = "category-pills", if = "{{= vars.m_mod_page}}") {
        let cat-tight = "boxWidth<460"
        position = absolute; x = 13px; y = 8px; exitDuration = 0ms
        width = "{{= vars.cat_tight ? max(0,boxWidth-26) : max(0,boxWidth-196)}}"; height = 22px
        layout = row; align = center; gap = 5px; padding = 0px; overflow = hidden

        button (id = "nav-all", action = "page:all", style = "nc-cat-pill", tooltip = "{{i18n.ui.all}}") {
          width = "{{= vars.cat_tight ? max(30,(boxWidth-25)/6) : max(36,textWidth(i18n.ui.all,7.2,'studio-sans-medium')+18)}}"
          background = "{{= page=='all' ? vars.t_on_solid : vars.t_off}}"
          borderColor = "{{= page=='all' ? vars.t_ring : vars.t_off_border}}"
          hover { background = "{{= page=='all' ? vars.t_on_solid : vars.t_off_hover}}"; borderColor = "{{= page=='all' ? vars.t_ring : vars.d_border_hi}}" }
          text "{{i18n.ui.all}}" { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= vars.cat_tight ? 6.4 : 7.2}}"; textAlign = center; color = "{{= page=='all' ? vars.d_text : vars.d_subtle}}" }
        }
        button (id = "nav0", action = "page:features", style = "nc-cat-pill", tooltip = "{{i18n.ui.visuals}}") {
          width = "{{= vars.cat_tight ? max(30,(boxWidth-25)/6) : max(44,textWidth(i18n.ui.visuals,7.2,'studio-sans-medium')+18)}}"
          background = "{{= page=='features' ? vars.t_on_solid : vars.t_off}}"
          borderColor = "{{= page=='features' ? vars.t_ring : vars.t_off_border}}"
          hover { background = "{{= page=='features' ? vars.t_on_solid : vars.t_off_hover}}"; borderColor = "{{= page=='features' ? vars.t_ring : vars.d_border_hi}}" }
          text "{{i18n.ui.visuals}}" { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= vars.cat_tight ? 6.4 : 7.2}}"; textAlign = center; color = "{{= page=='features' ? vars.d_text : vars.d_subtle}}" }
        }
        button (id = "nav-camera", action = "page:camera", style = "nc-cat-pill", tooltip = "{{i18n.ui.camera}}") {
          width = "{{= vars.cat_tight ? max(30,(boxWidth-25)/6) : max(44,textWidth(i18n.ui.camera,7.2,'studio-sans-medium')+18)}}"
          background = "{{= page=='camera' ? vars.t_on_solid : vars.t_off}}"
          borderColor = "{{= page=='camera' ? vars.t_ring : vars.t_off_border}}"
          hover { background = "{{= page=='camera' ? vars.t_on_solid : vars.t_off_hover}}"; borderColor = "{{= page=='camera' ? vars.t_ring : vars.d_border_hi}}" }
          text "{{i18n.ui.camera}}" { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= vars.cat_tight ? 6.4 : 7.2}}"; textAlign = center; color = "{{= page=='camera' ? vars.d_text : vars.d_subtle}}" }
        }
        button (id = "nav-world", action = "page:world", style = "nc-cat-pill", tooltip = "{{i18n.ui.world}}") {
          width = "{{= vars.cat_tight ? max(30,(boxWidth-25)/6) : max(36,textWidth(i18n.ui.world,7.2,'studio-sans-medium')+18)}}"
          background = "{{= page=='world' ? vars.t_on_solid : vars.t_off}}"
          borderColor = "{{= page=='world' ? vars.t_ring : vars.t_off_border}}"
          hover { background = "{{= page=='world' ? vars.t_on_solid : vars.t_off_hover}}"; borderColor = "{{= page=='world' ? vars.t_ring : vars.d_border_hi}}" }
          text "{{i18n.ui.world}}" { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= vars.cat_tight ? 6.4 : 7.2}}"; textAlign = center; color = "{{= page=='world' ? vars.d_text : vars.d_subtle}}" }
        }
        button (id = "nav-player", action = "page:player", style = "nc-cat-pill", tooltip = "{{i18n.ui.player}}") {
          width = "{{= vars.cat_tight ? max(30,(boxWidth-25)/6) : max(40,textWidth(i18n.ui.player,7.2,'studio-sans-medium')+18)}}"
          background = "{{= page=='player' ? vars.t_on_solid : vars.t_off}}"
          borderColor = "{{= page=='player' ? vars.t_ring : vars.t_off_border}}"
          hover { background = "{{= page=='player' ? vars.t_on_solid : vars.t_off_hover}}"; borderColor = "{{= page=='player' ? vars.t_ring : vars.d_border_hi}}" }
          text "{{i18n.ui.player}}" { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= vars.cat_tight ? 6.4 : 7.2}}"; textAlign = center; color = "{{= page=='player' ? vars.d_text : vars.d_subtle}}" }
        }
        button (id = "nav2", action = "page:hud", style = "nc-cat-pill", tooltip = "{{i18n.section.hud}}") {
          width = "{{= vars.cat_tight ? max(30,(boxWidth-25)/6) : max(36,textWidth(i18n.section.hud,7.2,'studio-sans-medium')+18)}}"
          background = "{{= page=='hud' ? vars.t_on_solid : vars.t_off}}"
          borderColor = "{{= page=='hud' ? vars.t_ring : vars.t_off_border}}"
          hover { background = "{{= page=='hud' ? vars.t_on_solid : vars.t_off_hover}}"; borderColor = "{{= page=='hud' ? vars.t_ring : vars.d_border_hi}}" }
          text "{{i18n.section.hud}}" { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; fontFamily = studio-sans-medium; fontSize = "{{= vars.cat_tight ? 6.4 : 7.2}}"; textAlign = center; color = "{{= page=='hud' ? vars.d_text : vars.d_subtle}}" }
        }
      }

      // Right sub-bar filter chips: [• Активные] + [Профиль ▾]
      row (id = "sub-right", if = "{{= vars.m_mod_page && boxWidth>=460}}") {
        let p-lbl = "len(activeProfileName)>0 ? activeProfileName : (settings.language=='ru' ? 'Основной' : 'Default')"
        let p-w = "min(108,max(58,textWidth(vars.p_lbl,6.6,'studio-sans-medium')+24))"
        let f-w = "max(60,textWidth(i18n.ui.active_only,6.7,'studio-sans-medium')+23)"
        position = absolute; right = 12px; y = 8px; exitDuration = 0ms
        width = "{{= vars.f_w + 6 + vars.p_w}}"; height = 22px
        layout = row; align = center; justify = end; gap = 6px; padding = 0px

        button (id = "filter-active", action = "ui-toggle:onlyEnabled", tooltip = "{{i18n.ui.active_only}}") {
          width = "{{= vars.f_w}}"; height = 22px; padding = "0px 9px"
          layout = row; align = center; justify = center; gap = 5px
          borderRadius = "{{= vars.r_pill}}"; borderWidth = "{{= theme.borderWidth}}"
          background = "{{= ui.onlyEnabled ? vars.d_accent_soft : vars.t_off}}"
          borderColor = "{{= ui.onlyEnabled ? vars.t_ring : vars.t_off_border}}"
          pressScale = .97; transitionDuration = 160ms; easing = "spring-snappy"
          hover { background = "{{= ui.onlyEnabled ? vars.d_accent_soft : vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
          circle { width = 3.8px; height = 3.8px; fill = "{{= vars.d_bead_on}}" }
          text "{{i18n.ui.active_only}}" { height = 100%; fontFamily = studio-sans-medium; fontSize = 6.7px; color = "{{= ui.onlyEnabled ? vars.d_text : vars.d_subtle}}" }
        }

        button (id = "profile-quick", action = "sequence:page:settings;ui-set:settingsSection:profiles", tooltip = "{{i18n.ui.settings_profiles}}") {
          width = "{{= vars.p_w}}"; height = 22px; padding = "0px 8px"
          layout = row; align = center; justify = center; gap = 4.5px
          borderRadius = "{{= vars.r_pill}}"; borderWidth = "{{= theme.borderWidth}}"
          background = "{{= vars.t_off}}"; borderColor = "{{= vars.t_off_border}}"
          pressScale = .97; transitionDuration = 160ms; easing = "spring-snappy"
          hover { background = "{{= vars.t_off_hover}}"; borderColor = "{{= vars.d_border_hi}}" }
          text "{{= vars.p_lbl}}" { maxWidth = 80px; height = 100%; fontFamily = studio-sans-medium; fontSize = 6.6px; color = "{{= vars.d_subtle}}" }
          icon (src = "chevron-down") { width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" }
        }
      }

      // Non-module pages sub-header title (Settings, Cosmetics, Waypoints, Events, Music)
      text "{{= page=='waypoints' ? i18n.module.waypoints.label : page=='events' ? i18n.hwEvents.title : page=='music' ? i18n.music.title : page=='cosmetics' ? i18n.cosmetics.title : i18n.ui.settings}}" (id = "page-title", if = "{{= !vars.m_mod_page && (page!='settings' || boxWidth>=340)}}") {
        position = absolute; x = 14px; y = 0px
        width = "{{= max(0, boxWidth - (page=='settings' ? min(296,boxWidth-16) : 28))}}"
        height = 100%; fontFamily = studio-sans-medium; fontSize = 9.4px; color = "{{= vars.d_text}}"
      }

      panel (id = "settings-tabs", if = "page=settings") {
        let st-cell = "max(0,(boxWidth-4)/4)"
        position = absolute; right = "{{= boxWidth<340 ? 10 : 12}}"; y = 7px; exitDuration = 0ms
        width = "{{= boxWidth<340 ? max(168,boxWidth-20) : min(286,max(196,boxWidth-120))}}"; height = 24px
        layout = absolute; padding = 0px
        background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_well_border}}"
        panel (id = "settings-tab-pill") {
          position = absolute
          x = "{{= 2 + (ui.settingsSection=='interface' ? 1 : ui.settingsSection=='keybinds' ? 2 : ui.settingsSection=='profiles' ? 3 : 0)*vars.st_cell}}"
          y = 2px; width = "{{= vars.st_cell}}"; height = 20px; layout = absolute
          background = "{{= vars.t_on_solid}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.t_on_border}}"; borderRadius = "{{= vars.r_sm}}"
          animateLayout = true; transitionDuration = 190ms; easing = "spring-snappy"
        }
        button "{{i18n.ui.appearance}}" (id = "settings-appearance", action = "ui-set:settingsSection:appearance", style = "nc-seg-tab-abs") {
          x = 2px; width = "{{= vars.st_cell}}"
          color = "{{= ui.settingsSection=='appearance' ? vars.d_text : vars.d_muted}}"
        }
        button "{{i18n.ui.interface}}" (id = "settings-interface", action = "ui-set:settingsSection:interface", style = "nc-seg-tab-abs") {
          x = "{{= 2 + vars.st_cell}}"; width = "{{= vars.st_cell}}"
          color = "{{= ui.settingsSection=='interface' ? vars.d_text : vars.d_muted}}"
        }
        button "{{i18n.ui.key_bindings}}" (id = "settings-keybinds", action = "ui-set:settingsSection:keybinds", style = "nc-seg-tab-abs") {
          x = "{{= 2 + vars.st_cell*2}}"; width = "{{= vars.st_cell}}"
          color = "{{= ui.settingsSection=='keybinds' ? vars.d_text : vars.d_muted}}"
        }
        button "{{i18n.ui.settings_profiles}}" (id = "settings-profiles", action = "ui-set:settingsSection:profiles", style = "nc-seg-tab-abs") {
          x = "{{= 2 + vars.st_cell*3}}"; width = "{{= vars.st_cell}}"
          color = "{{= ui.settingsSection=='profiles' ? vars.d_text : vars.d_muted}}"
        }
      }

      rect { position = absolute; x = 0px; bottom = 0px; width = 100%; height = .65px; fill = "{{= vars.d_hairline}}" }
    }

    // 3-Column Masonry of Translucent Frosted Glass Module Pads (1:1 with reference .mod-card!)
    column (id = "modules-list", if = "{{= vars.m_mod_page}}", style = "nc-scroll") {
      text "{{i18n.ui.no_results}}" (if = "{{= retainedCount('categoryModules')==0}}", style = "nc-caption") { height = 28px; fontSize = 7.2px; textAlign = center }
      repeat (source = "categoryModules", as = "module", key = "{{module.id}}") {
        width = 100%; layout = masonry; columns = 3; minCellWidth = 172px; masonryStable = true; gap = 8px; padding = "0px 0px 8px 0px"
        panel (id = "card.{{module.id}}", scope = "module.{{module.id}}", selection-state = "expanded") {
          width = 100%; layout = column; gap = 0px; padding = 0px; overflow = hidden
          background = "{{= module.enabled ? vars.t_on_solid : vars.t_off}}"
          borderRadius = "{{= vars.r_card}}"; borderWidth = "{{= local.expanded ? min(2.4,theme.borderWidth*1.16) : theme.borderWidth}}"
          borderColor = "{{= local.expanded ? vars.t_ring : module.enabled ? vars.t_on_border : vars.t_off_border}}"
          animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 180ms; exitDuration = 0ms; animationStagger = 3ms
          transitionDuration = 190ms; easing = "spring-gentle"; animateLayout = true; animateValue = true

          // Inset drawer backdrop & seam driven by live boxHeight so rapid expand/collapse never flashes or leaks corners
          rect {
            position = absolute; x = .75px; y = 48px; width = "{{= max(0,boxWidth-1.5)}}"; height = "{{= max(0,boxHeight-48.75)}}"
            radiusTopLeft = 0px; radiusTopRight = 0px
            radiusBottomLeft = "{{= max(0,vars.r_card-.75)}}"; radiusBottomRight = "{{= max(0,vars.r_card-.75)}}"
            fill = "{{= vars.d_glass_deep}}"; animateLayout = false; exitDuration = 0ms
          }
          rect {
            position = absolute; x = .75px; y = 47.6px; width = "{{= max(0,boxWidth-1.5)}}"; height = "{{= boxHeight>49.2 ? .65 : 0}}"
            fill = "{{= vars.d_hairline}}"; animateLayout = false; exitDuration = 0ms
          }

          button (id = "{{= vars.m_prefix}}{{module.id}}", action = "toggle:{{module.bind}}", secondary-action = "local-toggle:expanded", middle-action = "bind-module:{{module.id}}", tooltip = "{{module.label}}") {
            width = 100%; height = 48px; layout = absolute; padding = 0px; borderWidth = 0px; background = #00000000; pressScale = 1
            radiusTopLeft = "{{= vars.r_card}}"; radiusTopRight = "{{= vars.r_card}}"
            radiusBottomLeft = "{{= local.expanded ? 0 : vars.r_card}}"; radiusBottomRight = "{{= local.expanded ? 0 : vars.r_card}}"
            hover { background = "{{= alphaColor(vars.d_text,.035)}}" }
            active { background = "{{= alphaColor(vars.d_text,.055)}}" }

            // Top row: direct icon + title left, persistent crossfading status bead right (zero 1-frame pop on rapid clicks)
            icon (src = "{{module.icon}}") {
              position = absolute; x = 9.5px; y = 7.75px; width = 11px; height = 11px; strokeWidth = 1.55px
              color = "{{= (module.enabled || local.expanded) ? vars.d_text : vars.d_muted}}"
            }
            text "{{module.label}}" {
              position = absolute; x = 25px; y = 7.25px
              width = "{{= max(0,boxWidth-46)}}"; height = 12px
              fontFamily = studio-sans-medium; fontSize = 8.0px
              color = "{{= module.enabled ? vars.d_text : vars.d_text_off}}"
            }

            // Status Bead: persistent concentric glow + ring/dot crossfade (smooth at any click speed)
            circle {
              position = absolute; right = 6.6px; y = 7.6px; width = 11px; height = 11px
              fill = "{{= (module.enabled && (!vars.is_light || vars.has_acc)) ? alphaColor(vars.d_bead_on, vars.is_light ? .04 : .06) : '#00000000'}}"
              animateValue = true; transitionDuration = 170ms; easing = "spring-snappy"
            }
            circle {
              position = absolute; right = 7.9px; y = 8.9px; width = 8.4px; height = 8.4px
              fill = "{{= module.enabled ? alphaColor(vars.d_bead_on, vars.is_light ? .045 : .11) : '#00000000'}}"
              animateValue = true; transitionDuration = 170ms; easing = "spring-snappy"
            }
            circle {
              position = absolute; right = 8.8px; y = 9.8px; width = 6.6px; height = 6.6px
              fill = "{{= module.enabled ? alphaColor(vars.d_bead_on, vars.is_light ? .09 : .18) : '#00000000'}}"
              animateValue = true; transitionDuration = 170ms; easing = "spring-snappy"
            }
            rect {
              position = absolute; right = 9.5px; y = 10.5px; width = 5.2px; height = 5.2px; radius = 2.6px
              fill = "{{= module.enabled ? vars.d_bead_on : '#00000000'}}"
              stroke = "{{= module.enabled ? '#00000000' : vars.d_bead_off}}"; strokeWidth = .95px
              animateValue = true; transitionDuration = 170ms; easing = "spring-snappy"
            }

            // Bottom row: concise summary left, optional Geist Mono bind keycap + subtle chevron right
            text "{{module.summary}}" {
              position = absolute; x = 9.5px; y = 28px
              width = "{{= max(0,boxWidth - (bindingCaptureModule==module.id || len(module.cardBindingLabel)>0 ? 52 : 26))}}"; height = 10.5px
              fontSize = 6.8px; color = "{{= module.enabled ? vars.d_subtle : vars.d_muted}}"
            }
            rect (if = "{{= bindingCaptureModule==module.id || len(module.cardBindingLabel)>0}}") {
              position = absolute; right = 21.5px; y = 26.5px
              width = "{{= bindingCaptureModule==module.id ? 19 : min(42,max(14,textWidth(module.cardBindingLabel,5.9,'geist-mono')+7))}}"; height = 13.5px
              radius = "{{= vars.r_sm}}"
              fill = "{{= bindingCaptureModule==module.id ? vars.d_accent : vars.d_well}}"
              stroke = "{{= bindingCaptureModule==module.id ? vars.d_accent : vars.d_well_border}}"; strokeWidth = "{{= theme.borderWidth*.84}}"
            }
            text "{{= bindingCaptureModule==module.id ? '...' : module.cardBindingLabel}}" (if = "{{= bindingCaptureModule==module.id || len(module.cardBindingLabel)>0}}") {
              position = absolute; right = 21.5px; y = 26.5px
              width = "{{= bindingCaptureModule==module.id ? 19 : min(42,max(14,textWidth(module.cardBindingLabel,5.9,'geist-mono')+7))}}"; height = 13.5px
              fontFamily = geist-mono; fontSize = 5.9px; textAlign = center
              color = "{{= bindingCaptureModule==module.id ? vars.d_on_accent : vars.d_subtle}}"
            }
            icon (src = "{{= local.expanded ? 'chevron-up' : 'chevron-down'}}") {
              position = absolute; right = 8.5px; y = 29.5px; width = 7.5px; height = 7.5px
              color = "{{= local.expanded ? vars.d_text : vars.d_dim}}"
            }
          }

          button (id = "module-toggle.{{module.id}}", action = "toggle:{{module.bind}}", secondary-action = "local-toggle:expanded", middle-action = "bind-module:{{module.id}}", tooltip = "{{module.label}}", visual = "none") {
            position = absolute; right = 4px; y = 4px; width = 20px; height = 19px; padding = 0px; borderWidth = 0px; background = #00000000; hoverScale = 1; pressScale = 1
            hover { background = #00000000 }
          }
          button (id = "expand.{{module.id}}", action = "local-toggle:expanded", secondary-action = "local-toggle:expanded", middle-action = "bind-module:{{module.id}}", tooltip = "{{= local.expanded ? i18n.ui.collapse_module : i18n.ui.expand_module}}", visual = "none") {
            position = absolute; right = 4px; y = 26px; width = 22px; height = 20px; padding = 0px; borderWidth = 0px; borderRadius = "{{= vars.r_sm}}"; background = #00000000; hoverScale = 1; pressScale = 1
            hover { background = #00000000 }
          }

          column (if = "local.expanded", style = "nc-drawer") {
                button (id = "binding-zoom", if = "module.id=zoom", action = "bind-key:zoom", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.hold_keybind}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{zoomBindingLabel}}" (style = "nc-keycap")
                }
                button (id = "binding-freelook", if = "module.id=freelook", action = "bind-key:freelook", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.hold_keybind}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{freelookBindingLabel}}" (style = "nc-keycap")
                }
                button (id = "binding-waypoint", if = "module.id=waypoints", action = "bind-key:waypoint", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.quick_waypoint_key}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{waypointBindingLabel}}" (style = "nc-keycap")
                }
                button (id = "binding-mapSettings", if = "{{= module.id=='minimap' || module.id=='worldMap'}}", action = "bind-key:mapSettings", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.map_settings_key}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{mapSettingsBindingLabel}}" (style = "nc-keycap")
                }
                button (id = "binding-mapEnlarge", if = "module.id=minimap", action = "bind-key:mapEnlarge", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.map_enlarge_key}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{mapEnlargeBindingLabel}}" (style = "nc-keycap")
                }
                button (id = "binding-worldMap", if = "module.id=worldMap", action = "bind-key:worldMap", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.world_map_key}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{worldMapBindingLabel}}" (style = "nc-keycap")
                }
                button (id = "binding-replay", if = "module.id=replay", action = "bind-key:replay", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.replay_save_key}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{replayBindingLabel}}" (style = "nc-keycap")
                }
                button (id = "bind-module.{{module.id}}", action = "bind-module:{{module.id}}", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.module_keybind}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{= bindingCaptureModule==module.id ? i18n.ui.press_a_key : module.bindingLabel}}" (style = "nc-keycap") {
                    background = "{{= bindingCaptureModule==module.id ? vars.d_accent : vars.d_well}}"
                    borderColor = "{{= bindingCaptureModule==module.id ? vars.d_accent : vars.d_well_border}}"
                    color = "{{= bindingCaptureModule==module.id ? vars.d_on_accent : vars.d_subtle}}"
                  }
                }
                button (id = "binding-waypointsMenu", if = "module.id=waypoints", action = "bind-key:waypointsMenu", style = "nc-bind-row") {
                  icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                  text "{{i18n.ui.waypoints_menu_key}}" { height = 100%; grow = 1; padding = 0px; fontSize = 6.8px; color = "{{= vars.d_subtle}}"; textOverflow = ellipsis }
                  text "{{waypointsMenuBindingLabel}}" (style = "nc-keycap")
                }
                text "{{i18n.ui.escape_cancels_delete_unbinds}}" (if = "{{= bindingCaptureModule==module.id || (module.id=='zoom' && bindingCapture=='zoom') || (module.id=='freelook' && bindingCapture=='freelook') || (module.id=='waypoints' && (bindingCapture=='waypoint' || bindingCapture=='waypointsMenu')) || (module.id=='minimap' && (bindingCapture=='mapSettings' || bindingCapture=='mapEnlarge')) || (module.id=='worldMap' && (bindingCapture=='worldMap' || bindingCapture=='mapSettings'))}}", style = "nc-caption")
                column (if = "module.id=crosshair") { width = 100%; gap = 7px; align = center
                  row (if = "{{= crosshair.targetShapeEnabled && crosshair.targetShape=='custom'}}", style = "nc-actions") {
                    button "{{i18n.crosshair.layer_normal}}" (id = "crosshair-layer-normal", style = "nc-btn", action = "pixel-layer:normal") {
                      background = "{{= ui.crosshairLayer!='target' ? alphaColor(vars.d_accent,.2) : vars.d_raised}}"
                      color = "{{= ui.crosshairLayer!='target' ? vars.d_text : vars.d_muted}}"
                    }
                    button "{{i18n.crosshair.layer_target}}" (id = "crosshair-layer-target", style = "nc-btn", action = "pixel-layer:target") {
                      background = "{{= ui.crosshairLayer=='target' ? alphaColor(vars.d_accent,.2) : vars.d_raised}}"
                      color = "{{= ui.crosshairLayer=='target' ? vars.d_text : vars.d_muted}}"
                    }
                    button "{{i18n.crosshair.copy_to_target}}" (id = "crosshair-copy-target", style = "nc-btn", action = "pixel-copy-to-target")
                  }
                  row (style = "nc-actions") {
                    button "15" (style = "nc-btn", action = "pixel-size:15") {
                      background = "{{= crosshair.pattern.size==15 ? vars.t_on_solid : vars.d_pill_bg}}"
                      borderColor = "{{= crosshair.pattern.size==15 ? vars.t_ring : vars.d_pill_border}}"
                    }
                    button "21" (style = "nc-btn", action = "pixel-size:21") {
                      background = "{{= crosshair.pattern.size==21 ? vars.t_on_solid : vars.d_pill_bg}}"
                      borderColor = "{{= crosshair.pattern.size==21 ? vars.t_ring : vars.d_pill_border}}"
                    }
                    button "31" (style = "nc-btn", action = "pixel-size:31") {
                      background = "{{= crosshair.pattern.size==31 ? vars.t_on_solid : vars.d_pill_bg}}"
                      borderColor = "{{= crosshair.pattern.size==31 ? vars.t_ring : vars.d_pill_border}}"
                    }
                    button (style = "nc-icon-btn", action = "pixel-clear", tooltip = "{{i18n.ui.delete}}") { grow = 0; width = 24px; icon (src = "trash") { width = 9px; height = 9px } }
                  }
                  panel {
                    padding = 5px; align = center; justify = center
                    background = "{{= vars.d_well}}"; borderWidth = .6px; borderColor = "{{= vars.d_well_border}}"; borderRadius = "{{= vars.r_ctrl}}"
                    pixel-grid (id = "pixel-grid")
                  }
                  color "{{i18n.ui.brush_colour}}" (if = "crosshair.colorMode=pixels", bind = "ui.brushColor")
                  row (style = "nc-actions") { gap = 3px
                    button "MC" (style = "nc-btn", action = "pixel-preset:vanilla", tooltip = "{{i18n.ui.minecraft}}") { padding = 0px }
                    button "•" (style = "nc-btn", action = "pixel-preset:dot") { padding = 0px }
                    button "+" (style = "nc-btn", action = "pixel-preset:cross") { padding = 0px }
                    button "×" (style = "nc-btn", action = "pixel-preset:x") { padding = 0px }
                    button (style = "nc-btn", action = "pixel-preset:ring") { padding = 0px; icon (src = "crosshair") { width = 9px; height = 9px } }
                    button "◇" (style = "nc-btn", action = "pixel-preset:diamond") { padding = 0px }
                    button "[ ]" (style = "nc-btn", action = "pixel-preset:brackets") { padding = 0px }
                  }
                  column (if = "{{= crosshair.targetShapeEnabled || crosshair.targetHighlight}}") { width = 100%; gap = 4px; align = center
                    text "{{i18n.crosshair.target_preview}}" (style = "nc-caption")
                    crosshair (id = "crosshair-target-preview", source = "target-preview") { width = 112px; height = 64px }
                  }
                }
                column (if = "module.id=waypoints") { width = 100%; gap = 7px
                  toggle "{{i18n.waypoint.death_points}}" (bind = "waypoints.deathPoints", visual = "compact")
                  slider "{{i18n.field.badgeSize}}" (bind = "waypoints.badge", min = ".5", max = "2", step = ".05") { height = 32px }
                  toggle "{{i18n.field.waypoints.chatCoordinates}}" (bind = "waypoints.chatCoordinates", visual = "compact")
                  toggle "{{i18n.field.waypoints.hideNearby}}" (bind = "waypoints.hideNearby", visual = "compact")
                  slider "{{i18n.field.waypoints.hideNearbyRadius}}" (if = "waypoints.hideNearby", bind = "waypoints.hideNearbyRadius", min = "1", max = "100", step = "1") { height = 32px }
                  button "{{i18n.waypoint.open_manager}}" (id = "waypoints-open-tab", style = "nc-btn", action = "page:waypoints") { height = 24px; fontSize = 7px }
                }
                column (if = "module.id=nametags", style = "nc-controls") {
                  panel (style = "nc-sub") {
                    row { width = 100%; height = 18px; layout = row; align = center; gap = 6px
                      text "{{i18n.nametags.layout.title}}" (style = "nc-section") { grow = 1 }
                      button "{{i18n.nametags.layout.reset}}" (id = "nametags-reset-layout", style = "nc-btn", action = "nametags-reset-layout") { grow = 0; width = 62px; height = 17px; padding = "0px 6px"; fontSize = 6px; borderRadius = "{{= vars.r_sm}}" }
                    }
                    nametag-layout (id = "nametag-layout") { width = 100%; height = 114px }
                    text "{{i18n.nametags.layout.hint}}" (style = "nc-caption") { height = 16px; textOverflow = wrap }
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.nametags.group.general}}" (style = "nc-section")
                    toggle "{{i18n.field.ownNametag}}" (id = "nametags.ownNametag", bind = "nametags.ownNametag", visual = "compact")
                    toggle "{{i18n.field.invisibleArmorNametag}}" (id = "nametags.invisibleArmorNametag", bind = "nametags.invisibleArmorNametag", visual = "compact")
                    toggle "{{i18n.field.showInvisible}}" (id = "nametags.showInvisible", bind = "nametags.showInvisible", visual = "compact")
                    slider "{{i18n.field.scale}}" (id = "nametags.scale", bind = "nametags.scale", min = ".5", max = "2", step = ".05")
                    slider "{{i18n.field.height}}" (id = "nametags.height", bind = "nametags.height", min = "0", max = "1.2", step = ".02")
                    slider "{{i18n.field.nametags.gapX}}" (id = "nametags.gapX", bind = "nametags.gapX", min = "0", max = "16", step = ".5")
                    slider "{{i18n.field.nametags.gapY}}" (id = "nametags.gapY", bind = "nametags.gapY", min = "0", max = "16", step = ".5")
                    slider "{{i18n.field.maxDistance}}" (id = "nametags.maxDistance", bind = "nametags.maxDistance", min = "8", max = "128", step = "2")
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.nametags.group.health}}" (style = "nc-section")
                    toggle "{{i18n.field.nametags.showHealth}}" (id = "nametags.showHealth", bind = "nametags.showHealth", visual = "compact")
                    choice "{{i18n.field.style}}" (id = "nametags.healthStyle", if = "nametags.showHealth", bind = "nametags.healthStyle", options = "hearts|pill", option-labels = "{{i18n.choice.playerHealth.hearts}}|{{i18n.choice.playerHealth.pill}}")
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.nametags.group.totems}}" (style = "nc-section")
                    toggle "{{i18n.field.nametags.showTotems}}" (id = "nametags.showTotems", bind = "nametags.showTotems", visual = "compact")
                    toggle "{{i18n.field.totemCounter.showZero}}" (id = "nametags.totemShowZero", if = "nametags.showTotems", bind = "nametags.totemShowZero", visual = "compact")
                    toggle "{{i18n.field.totemCounter.resetOnDeath}}" (id = "nametags.totemResetOnDeath", if = "nametags.showTotems", bind = "nametags.totemResetOnDeath", visual = "compact")
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.nametags.group.ping}}" (style = "nc-section")
                    toggle "{{i18n.field.nametags.showPing}}" (id = "nametags.showPing", bind = "nametags.showPing", visual = "compact")
                    choice "{{i18n.field.style}}" (id = "nametags.pingStyle", if = "nametags.showPing", bind = "nametags.pingStyle", options = "badge|text", option-labels = "{{i18n.choice.playerPing.badge}}|{{i18n.choice.playerPing.text}}")
                    toggle "{{i18n.field.playerPing.showSelf}}" (id = "nametags.pingShowSelf", if = "nametags.showPing", bind = "nametags.pingShowSelf", visual = "compact")
                    toggle "{{i18n.field.playerPing.inTab}}" (id = "nametags.pingInTab", bind = "nametags.pingInTab", visual = "compact")
                    toggle "{{i18n.field.playerPing.tabKeepBars}}" (id = "nametags.pingTabKeepBars", if = "nametags.pingInTab", bind = "nametags.pingTabKeepBars", tooltip = "{{i18n.desc.nametags.pingTabKeepBars}}", visual = "compact")
                    toggle "{{i18n.field.playerPing.colored}}" (id = "nametags.pingColored", if = "{{= nametags.showPing || nametags.pingInTab}}", bind = "nametags.pingColored", tooltip = "{{i18n.desc.nametags.pingColored}}", visual = "compact")
                  }
                }
                column (if = "module.id=viewmodel", style = "nc-controls") {
                  panel (style = "nc-sub") {
                    text "{{i18n.viewmodel.editor_hint}}" (style = "nc-caption") { height = 22px; textOverflow = wrap }
                    button "{{i18n.viewmodel.open_editor}}" (id = "viewmodel-open-editor", style = "nc-btn nc-btn-primary", action = "editor-viewmodel") { height = 24px; fontSize = 7px }
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.snap}}" (id = "viewmodel.snap", bind = "viewmodel.snap", visual = "compact")
                    slider "{{i18n.field.translationSnap}}" (id = "viewmodel.translationSnap", if = "viewmodel.snap", bind = "viewmodel.translationSnap", min = ".01", max = ".25", step = ".01")
                    slider "{{i18n.field.rotationSnap}}" (id = "viewmodel.rotationSnap", if = "viewmodel.snap", bind = "viewmodel.rotationSnap", min = "1", max = "45", step = "1")
                    slider "{{i18n.field.scaleSnap}}" (id = "viewmodel.scaleSnap", if = "viewmodel.snap", bind = "viewmodel.scaleSnap", min = ".01", max = ".25", step = ".01")
                  }
                }
                column (if = "module.id=replay", style = "nc-controls") {
                  panel (style = "nc-sub") {
                    slider "{{i18n.field.replay.durationSeconds}}" (id = "replay.durationSeconds", bind = "replay.durationSeconds", min = "30", max = "600", step = "15")
                    slider "{{i18n.field.replay.fps}}" (id = "replay.fps", bind = "replay.fps", min = "30", max = "120", step = "30")
                    choice "{{i18n.field.replay.resolution}}" (id = "replay.resolution", bind = "replay.resolution", options = "native|fhd|hd", option-labels = "{{i18n.choice.replay.resolution.native}}|{{i18n.choice.replay.resolution.fhd}}|{{i18n.choice.replay.resolution.hd}}")
                    slider "{{i18n.field.replay.bitrateMbps}}" (id = "replay.bitrateMbps", bind = "replay.bitrateMbps", min = "10", max = "80", step = "5")
                    choice "{{i18n.field.replay.codec}}" (id = "replay.codec", bind = "replay.codec", options = "auto|hevc|h264", option-labels = "{{i18n.choice.replay.codec.auto}}|{{i18n.choice.replay.codec.hevc}}|{{i18n.choice.replay.codec.h264}}")
                    choice "{{i18n.field.replay.storage}}" (id = "replay.storage", bind = "replay.storage", options = "auto|ram|disk", option-labels = "{{i18n.choice.replay.storage.auto}}|{{i18n.choice.replay.storage.ram}}|{{i18n.choice.replay.storage.disk}}")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.replay.gameAudio}}" (id = "replay.gameAudio", bind = "replay.gameAudio", visual = "compact")
                    slider "{{i18n.field.replay.audioVolume}}" (id = "replay.audioVolume", if = "replay.gameAudio", bind = "replay.audioVolume", min = ".2", max = "1.5", step = ".05")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.replay.autoClipKill}}" (id = "replay.autoClipKill", bind = "replay.autoClipKill", visual = "compact")
                    toggle "{{i18n.field.replay.autoClipTotem}}" (id = "replay.autoClipTotem", bind = "replay.autoClipTotem", visual = "compact")
                    slider "{{i18n.field.replay.autoClipCooldownSec}}" (id = "replay.autoClipCooldownSec", if = "{{= replay.autoClipKill || replay.autoClipTotem}}", bind = "replay.autoClipCooldownSec", min = "10", max = "120", step = "5")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.replay.showHudIndicator}}" (id = "replay.showHudIndicator", bind = "replay.showHudIndicator", visual = "compact")
                    toggle "{{i18n.field.replay.showToast}}" (id = "replay.showToast", bind = "replay.showToast", visual = "compact")
                    row { width = 100%; height = 22px; gap = 6px
                      button "{{i18n.replay.save_now}}" (id = "replay-save-now", action = "replay-save", style = "nc-btn nc-btn-primary") { grow = 1; height = 22px }
                      button "{{i18n.replay.open_folder}}" (id = "replay-open-folder", action = "replay-folder", style = "nc-btn") { grow = 1; height = 22px }
                    }
                  }
                }
                column (if = "module.id=tooltips", style = "nc-controls") {
                  panel (style = "nc-sub") {
                    choice "{{i18n.field.tooltips.style}}" (id = "tooltips.style", bind = "tooltips.style", options = "hw|glass|vanilla", option-labels = "{{i18n.choice.tooltips.style.hw}}|{{i18n.choice.tooltips.style.glass}}|{{i18n.choice.tooltips.style.vanilla}}")
                    toggle "{{i18n.field.tooltips.showDurability}}" (id = "tooltips.showDurability", bind = "tooltips.showDurability", visual = "compact")
                    toggle "{{i18n.field.tooltips.showItemHeader}}" (id = "tooltips.showItemHeader", if = "tooltips.style=hw", bind = "tooltips.showItemHeader", visual = "compact")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.tooltips.shulkerPeek}}" (id = "tooltips.shulkerPeek", bind = "tooltips.shulkerPeek", visual = "compact")
                    choice "{{i18n.field.tooltips.peekMode}}" (id = "tooltips.peekMode", if = "tooltips.shulkerPeek", bind = "tooltips.peekMode", options = "compact|full", option-labels = "{{i18n.choice.tooltips.peekMode.compact}}|{{i18n.choice.tooltips.peekMode.full}}")
                    choice "{{i18n.field.tooltips.peekTrigger}}" (id = "tooltips.peekTrigger", if = "tooltips.shulkerPeek", bind = "tooltips.peekTrigger", options = "always|shift", option-labels = "{{i18n.choice.tooltips.peekTrigger.always}}|{{i18n.choice.tooltips.peekTrigger.shift}}")
                    toggle "{{i18n.field.tooltips.colorByShulker}}" (id = "tooltips.colorByShulker", if = "tooltips.shulkerPeek", bind = "tooltips.colorByShulker", visual = "compact")
                    toggle "{{i18n.field.tooltips.hideVanillaList}}" (id = "tooltips.hideVanillaList", if = "tooltips.shulkerPeek", bind = "tooltips.hideVanillaList", visual = "compact")
                    text "{{i18n.tooltips.ctrl_peek_hint}}" (if = "tooltips.shulkerPeek", style = "nc-caption") { height = 16px; textOverflow = wrap }
                  }
                }
                column (if = "module.id=minimap", style = "nc-controls") {
                  row (style = "nc-actions") {
                    button "{{i18n.worldMap.open_waypoints_button}}" (id = "minimap-waypoints-btn", style = "nc-btn", action = "page:waypoints") { grow = 1; height = 22px; fontSize = 6.8px }
                  }
                  panel (style = "nc-sub") {
                    choice "{{i18n.field.minimap.shape}}" (id = "minimap.shape", bind = "minimap.shape", options = "square|sharp|circle|diamond|hexagon|octagon", option-labels = "{{i18n.choice.minimap.shape.square}}|{{i18n.choice.minimap.shape.sharp}}|{{i18n.choice.minimap.shape.circle}}|{{i18n.choice.minimap.shape.diamond}}|{{i18n.choice.minimap.shape.hexagon}}|{{i18n.choice.minimap.shape.octagon}}")
                    slider "{{i18n.field.minimap.size}}" (id = "minimap.size", bind = "minimap.size", min = "72", max = "240", step = "4")
                    slider "{{i18n.field.minimap.zoom}}" (id = "minimap.zoom", bind = "minimap.zoom", min = ".5", max = "4", step = ".1")
                    slider "{{i18n.field.minimap.frameOpacity}}" (id = "minimap.frameOpacity", bind = "minimap.frameOpacity", min = "0", max = "1", step = ".05")
                    toggle "{{i18n.field.minimap.lockNorth}}" (id = "minimap.lockNorth", bind = "minimap.lockNorth", visual = "compact")
                    choice "{{i18n.field.minimap.enlargeMode}}" (id = "minimap.enlargeMode", bind = "minimap.enlargeMode", options = "hold|toggle", option-labels = "{{i18n.choice.minimap.enlargeMode.hold}}|{{i18n.choice.minimap.enlargeMode.toggle}}")
                    slider "{{i18n.field.minimap.enlargeSize}}" (id = "minimap.enlargeSize", bind = "minimap.enlargeSize", min = "160", max = "420", step = "8")
                    slider "{{i18n.field.minimap.enlargeZoom}}" (id = "minimap.enlargeZoom", bind = "minimap.enlargeZoom", min = ".35", max = "1.5", step = ".05")
                  }
                  panel (style = "nc-sub") {
                    choice "{{i18n.field.minimap.arrowStyle}}" (id = "minimap.arrowStyle", bind = "minimap.arrowStyle", options = "classic|modern|pointer|head|dot", option-labels = "{{i18n.choice.minimap.arrowStyle.classic}}|{{i18n.choice.minimap.arrowStyle.modern}}|{{i18n.choice.minimap.arrowStyle.pointer}}|{{i18n.choice.minimap.arrowStyle.head}}|{{i18n.choice.minimap.arrowStyle.dot}}")
                    slider "{{i18n.field.minimap.arrowScale}}" (id = "minimap.arrowScale", bind = "minimap.arrowScale", min = ".6", max = "1.8", step = ".05")
                    color "{{i18n.field.minimap.arrowColor}}" (id = "minimap.arrowColor", bind = "minimap.arrowColor")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.minimap.terrainShading}}" (id = "minimap.terrainShading", bind = "minimap.terrainShading", visual = "compact")
                    choice "{{i18n.field.minimap.reliefStyle}}" (id = "minimap.reliefStyle", if = "minimap.terrainShading", bind = "minimap.reliefStyle", options = "classic|vivid|contour|flat", option-labels = "{{i18n.choice.minimap.reliefStyle.classic}}|{{i18n.choice.minimap.reliefStyle.vivid}}|{{i18n.choice.minimap.reliefStyle.contour}}|{{i18n.choice.minimap.reliefStyle.flat}}")
                    slider "{{i18n.field.minimap.reliefStrength}}" (id = "minimap.reliefStrength", if = "minimap.terrainShading", bind = "minimap.reliefStrength", min = "0.5", max = "4", step = ".05")
                    toggle "{{i18n.field.minimap.biomeColors}}" (id = "minimap.biomeColors", bind = "minimap.biomeColors", visual = "compact")
                    toggle "{{i18n.field.minimap.blockLight}}" (id = "minimap.blockLight", bind = "minimap.blockLight", visual = "compact")
                    toggle "{{i18n.field.minimap.chunkGrid}}" (id = "minimap.chunkGrid", bind = "minimap.chunkGrid", visual = "compact")
                    toggle "{{i18n.field.minimap.showCompass}}" (id = "minimap.showCompass", bind = "minimap.showCompass", visual = "compact")
                    toggle "{{i18n.field.minimap.showCoords}}" (id = "minimap.showCoords", if = "!coordinates.enabled", bind = "minimap.showCoords", visual = "compact")
                    toggle "{{i18n.field.minimap.showWaypoints}}" (id = "minimap.showWaypoints", bind = "minimap.showWaypoints", visual = "compact")
                    toggle "{{i18n.field.minimap.offscreenWaypoints}}" (id = "minimap.offscreenWaypoints", if = "minimap.showWaypoints", bind = "minimap.offscreenWaypoints", visual = "compact")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.minimap.showPlayers}}" (id = "minimap.showPlayers", bind = "minimap.showPlayers", visual = "compact")
                    toggle "{{i18n.field.minimap.showPlayerHeads}}" (id = "minimap.showPlayerHeads", if = "minimap.showPlayers", bind = "minimap.showPlayerHeads", visual = "compact")
                    toggle "{{i18n.field.minimap.showPlayerNames}}" (id = "minimap.showPlayerNames", if = "minimap.showPlayers", bind = "minimap.showPlayerNames", visual = "compact")
                    toggle "{{i18n.field.minimap.showInvisiblePlayers}}" (id = "minimap.showInvisiblePlayers", if = "minimap.showPlayers", bind = "minimap.showInvisiblePlayers", visual = "compact")
                    slider "{{i18n.field.minimap.playerScale}}" (id = "minimap.playerScale", if = "minimap.showPlayers", bind = "minimap.playerScale", min = ".6", max = "1.8", step = ".05")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.minimap.showItems}}" (id = "minimap.showItems", bind = "minimap.showItems", visual = "compact")
                    choice "{{i18n.field.minimap.itemStyle}}" (id = "minimap.itemStyle", if = "minimap.showItems", bind = "minimap.itemStyle", options = "icons|dots", option-labels = "{{i18n.choice.minimap.itemStyle.icons}}|{{i18n.choice.minimap.itemStyle.dots}}")
                    toggle "{{i18n.field.minimap.itemBackground}}" (id = "minimap.itemBackground", if = "minimap.showItems", bind = "minimap.itemBackground", visual = "compact")
                    toggle "{{i18n.field.minimap.onlyValuableItems}}" (id = "minimap.onlyValuableItems", if = "minimap.showItems", bind = "minimap.onlyValuableItems", visual = "compact")
                    slider "{{i18n.field.minimap.itemScale}}" (id = "minimap.itemScale", if = "minimap.showItems", bind = "minimap.itemScale", min = ".6", max = "1.6", step = ".05")
                    choice "{{i18n.field.minimap.mobIconStyle}}" (id = "minimap.mobIconStyle", bind = "minimap.mobIconStyle", options = "icons|dots", option-labels = "{{i18n.choice.minimap.mobIconStyle.icons}}|{{i18n.choice.minimap.mobIconStyle.dots}}")
                    slider "{{i18n.field.minimap.mobScale}}" (id = "minimap.mobScale", bind = "minimap.mobScale", min = ".6", max = "1.8", step = ".05")
                    toggle "{{i18n.field.minimap.showHostileMobs}}" (id = "minimap.showHostileMobs", bind = "minimap.showHostileMobs", visual = "compact")
                    toggle "{{i18n.field.minimap.showNeutralMobs}}" (id = "minimap.showNeutralMobs", bind = "minimap.showNeutralMobs", visual = "compact")
                    toggle "{{i18n.field.minimap.showPassiveMobs}}" (id = "minimap.showPassiveMobs", bind = "minimap.showPassiveMobs", visual = "compact")
                    toggle "{{i18n.field.minimap.showOtherEntities}}" (id = "minimap.showOtherEntities", bind = "minimap.showOtherEntities", visual = "compact")
                    toggle "{{i18n.field.minimap.showMobNames}}" (id = "minimap.showMobNames", bind = "minimap.showMobNames", visual = "compact")
                    toggle "{{i18n.field.minimap.showExplosives}}" (id = "minimap.showExplosives", bind = "minimap.showExplosives", visual = "compact")
                  }
                  row (style = "nc-actions") {
                    button "{{i18n.worldMap.clear_world_cache}}" (id = "minimap-clear-world-btn", style = "nc-btn", action = "map-clear-world-cache") { grow = 1; height = 22px; fontSize = 6.6px }
                    button "{{i18n.worldMap.clear_all_cache}}" (id = "minimap-clear-all-btn", style = "nc-btn", action = "map-clear-all-cache") { grow = 1; height = 22px; fontSize = 6.6px }
                  }
                }
                column (if = "module.id=worldMap", style = "nc-controls") {
                  row (style = "nc-actions") {
                    button "{{i18n.worldMap.open_button}}" (id = "worldMap-open-btn", style = "nc-btn nc-btn-primary", action = "world-map-open") { grow = 1; height = 24px; fontSize = 7px }
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.worldMap.diskCache}}" (id = "worldMap.diskCache", bind = "worldMap.diskCache", visual = "compact")
                    toggle "{{i18n.field.worldMap.terrainShading}}" (id = "worldMap.terrainShading", bind = "worldMap.terrainShading", visual = "compact")
                    toggle "{{i18n.field.worldMap.biomeColors}}" (id = "worldMap.biomeColors", bind = "worldMap.biomeColors", visual = "compact")
                    toggle "{{i18n.field.worldMap.blockLight}}" (id = "worldMap.blockLight", bind = "worldMap.blockLight", visual = "compact")
                    toggle "{{i18n.field.worldMap.showGrid}}" (id = "worldMap.showGrid", bind = "worldMap.showGrid", visual = "compact")
                    toggle "{{i18n.field.worldMap.showCoordinatesBar}}" (id = "worldMap.showCoordinatesBar", bind = "worldMap.showCoordinatesBar", visual = "compact")
                  }
                  panel (style = "nc-sub") {
                    toggle "{{i18n.field.worldMap.showWaypoints}}" (id = "worldMap.showWaypoints", bind = "worldMap.showWaypoints", visual = "compact")
                    toggle "{{i18n.field.worldMap.showPlayers}}" (id = "worldMap.showPlayers", bind = "worldMap.showPlayers", visual = "compact")
                    toggle "{{i18n.field.worldMap.showInvisiblePlayers}}" (id = "worldMap.showInvisiblePlayers", if = "worldMap.showPlayers", bind = "worldMap.showInvisiblePlayers", visual = "compact")
                    toggle "{{i18n.field.worldMap.showItems}}" (id = "worldMap.showItems", bind = "worldMap.showItems", visual = "compact")
                    toggle "{{i18n.field.worldMap.showMobs}}" (id = "worldMap.showMobs", bind = "worldMap.showMobs", visual = "compact")
                    toggle "{{i18n.field.worldMap.showOtherEntities}}" (id = "worldMap.showOtherEntities", bind = "worldMap.showOtherEntities", visual = "compact")
                    toggle "{{i18n.field.worldMap.teleportCommand}}" (id = "worldMap.teleportCommand", bind = "worldMap.teleportCommand", visual = "compact")
                  }
                  row (style = "nc-actions") {
                    button "{{i18n.worldMap.clear_world_cache}}" (id = "worldMap-clear-world-btn", style = "nc-btn", action = "map-clear-world-cache") { grow = 1; height = 22px; fontSize = 6.6px }
                    button "{{i18n.worldMap.clear_all_cache}}" (id = "worldMap-clear-all-btn", style = "nc-btn", action = "map-clear-all-cache") { grow = 1; height = 22px; fontSize = 6.6px }
                  }
                }
                column (if = "module.id=soundControl", style = "nc-controls") {
                  panel (style = "nc-sub") {
                    text "{{i18n.soundControl.group.blocks}}" (style = "nc-section")
                    toggle "{{i18n.field.soundControl.muteBlocks}}" (id = "soundControl.muteBlocks", bind = "soundControl.muteBlocks", visual = "compact")
                    slider "{{i18n.field.soundControl.blockVolume}}" (id = "soundControl.blockVolume", if = "soundControl.muteBlocks", bind = "soundControl.blockVolume", min = "0", max = "1", step = ".05")
                    toggle "{{i18n.field.soundControl.filterStep}}" (id = "soundControl.filterStep", if = "soundControl.muteBlocks", bind = "soundControl.filterStep", visual = "compact")
                    toggle "{{i18n.field.soundControl.filterBreak}}" (id = "soundControl.filterBreak", if = "soundControl.muteBlocks", bind = "soundControl.filterBreak", visual = "compact")
                    toggle "{{i18n.field.soundControl.filterPlace}}" (id = "soundControl.filterPlace", if = "soundControl.muteBlocks", bind = "soundControl.filterPlace", visual = "compact")
                    toggle "{{i18n.field.soundControl.filterHit}}" (id = "soundControl.filterHit", if = "soundControl.muteBlocks", bind = "soundControl.filterHit", visual = "compact")
                    row (if = "soundControl.muteBlocks") { width = 100%; height = 24px; layout = row; gap = 4px
                      input (id = "sound-block-input", bind = "ui.soundBlockDraft", placeholder = "{{i18n.soundControl.block_placeholder}}", maxlength = "64") { grow = 1; height = 24px; fontSize = 6.8px }
                      button "{{i18n.soundControl.add_btn}}" (id = "sound-block-add-btn", style = "nc-btn nc-btn-primary", action = "sound-block-add-draft") { grow = 0; width = 62px; height = 24px; fontSize = 6.8px }
                    }
                    button "{{i18n.soundControl.add_crosshair}}" (id = "sound-block-crosshair-btn", if = "soundControl.muteBlocks", style = "nc-btn", action = "sound-block-add-crosshair") { height = 23px; fontSize = 6.8px }
                    text "{{i18n.soundControl.popular_hint}}" (if = "soundControl.muteBlocks", style = "nc-caption")
                    repeat (if = "soundControl.muteBlocks", source = "popularSoundBlocks", as = "chip", key = "{{chip.id}}", style = "nc-cape-grid") {
                      button "{{chip.label}}" (id = "sound-chip-{{chip.id}}", style = "nc-pill", action = "sound-block-toggle:{{chip.id}}") {
                        height = 20px; fontSize = 6.4px
                        borderColor = "{{= chip.muted ? vars.d_accent : vars.d_border}}"
                        background = "{{= chip.muted ? alphaColor(vars.d_accent,.16) : vars.d_raised}}"
                        color = "{{= chip.muted ? vars.d_text : vars.d_muted}}"
                      }
                    }
                    row (if = "{{= soundControl.muteBlocks && !soundMutedEmpty}}") { width = 100%; height = 18px; layout = row; align = center; gap = 4px
                      text "{{i18n.soundControl.active_hint}}" (style = "nc-caption") { grow = 1 }
                      button "{{i18n.soundControl.clear_blocks}}" (id = "sound-block-clear-btn", style = "nc-btn", action = "sound-block-clear") { grow = 0; width = 84px; height = 18px; fontSize = 6.1px; color = "{{= vars.d_danger}}" }
                    }
                    text "{{i18n.soundControl.empty_blocks}}" (if = "{{= soundControl.muteBlocks && soundMutedEmpty}}", style = "nc-caption") { height = 16px; textOverflow = wrap }
                    repeat (if = "soundControl.muteBlocks", source = "mutedBlocks", as = "blk", key = "{{blk.id}}") { gap = 4px
                      row { width = 100%; height = 23px; layout = row; align = center; gap = 6px; padding = "0px 7px"; background = "{{= vars.d_raised}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
                        text "{{blk.label}}" { grow = 1; height = 100%; fontSize = 6.9px }
                        button (id = "sound-remove-{{blk.id}}", style = "nc-wp-icon", action = "sound-block-remove:{{blk.id}}", tooltip = "{{i18n.ui.delete}}") { width = 18px; height = 18px; icon (src = "trash") { width = 6px; height = 6px; color = "{{= vars.d_danger}}" } }
                      }
                    }
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.soundControl.group.tnt}}" (style = "nc-section")
                    toggle "{{i18n.field.soundControl.customTnt}}" (id = "soundControl.customTnt", bind = "soundControl.customTnt", visual = "compact")
                    choice "{{i18n.field.soundControl.tntFusePreset}}" (id = "soundControl.tntFusePreset", if = "soundControl.customTnt", bind = "soundControl.tntFusePreset", options = "vanilla|note_pling|amethyst|anvil|bell|warden_sonic|mp3|custom", option-labels = "{{i18n.choice.soundPreset.vanilla}}|{{i18n.choice.soundPreset.note_pling}}|{{i18n.choice.soundPreset.amethyst}}|{{i18n.choice.soundPreset.anvil}}|{{i18n.choice.soundPreset.bell}}|{{i18n.choice.soundPreset.warden_sonic}}|{{i18n.choice.soundPreset.mp3}}|{{i18n.choice.soundPreset.custom}}")
                    choice "{{i18n.field.soundControl.tntExplodePreset}}" (id = "soundControl.tntExplodePreset", if = "soundControl.customTnt", bind = "soundControl.tntExplodePreset", options = "vanilla|warden_sonic|thunder|trident|amethyst|mute|mp3|custom", option-labels = "{{i18n.choice.soundPreset.vanilla}}|{{i18n.choice.soundPreset.warden_sonic}}|{{i18n.choice.soundPreset.thunder}}|{{i18n.choice.soundPreset.trident}}|{{i18n.choice.soundPreset.amethyst}}|{{i18n.choice.soundPreset.mute}}|{{i18n.choice.soundPreset.mp3}}|{{i18n.choice.soundPreset.custom}}")
                    column (if = "soundControl.customTnt") { width = 100%; gap = 4px
                      row { width = 100%; height = 24px; layout = row; align = center; gap = 5px; padding = "0px 7px"; background = "{{= vars.d_raised}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
                        column { grow = 1; gap = 1px
                          text "{{i18n.soundControl.mp3_fuse_label}}" { fontSize = 6.5px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
                          text "{{tntFuseMp3Label}}" { fontSize = 5.9px; color = "{{= tntFuseMp3Loaded ? vars.d_accent : vars.d_muted}}" }
                        }
                        button "{{i18n.soundControl.mp3_browse}}" (id = "sound-tnt-fuse-mp3-btn", style = "nc-btn nc-btn-primary", action = "sound-tnt-fuse-mp3-browse") { grow = 0; width = 58px; height = 17px; padding = "0px 7px"; fontSize = 6.2px; borderRadius = "{{= vars.r_sm}}" }
                        button (id = "sound-tnt-fuse-mp3-clear", if = "tntFuseMp3Loaded", style = "nc-wp-icon", action = "sound-tnt-fuse-mp3-clear", tooltip = "{{i18n.ui.delete}}") { width = 17px; height = 17px; icon (src = "trash") { width = 6px; height = 6px; color = "{{= vars.d_danger}}" } }
                      }
                      row { width = 100%; height = 24px; layout = row; align = center; gap = 5px; padding = "0px 7px"; background = "{{= vars.d_raised}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
                        column { grow = 1; gap = 1px
                          text "{{i18n.soundControl.mp3_explode_label}}" { fontSize = 6.5px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
                          text "{{tntExplodeMp3Label}}" { fontSize = 5.9px; color = "{{= tntExplodeMp3Loaded ? vars.d_accent : vars.d_muted}}" }
                        }
                        button "{{i18n.soundControl.mp3_browse}}" (id = "sound-tnt-explode-mp3-btn", style = "nc-btn nc-btn-primary", action = "sound-tnt-explode-mp3-browse") { grow = 0; width = 58px; height = 17px; padding = "0px 7px"; fontSize = 6.2px; borderRadius = "{{= vars.r_sm}}" }
                        button (id = "sound-tnt-explode-mp3-clear", if = "tntExplodeMp3Loaded", style = "nc-wp-icon", action = "sound-tnt-explode-mp3-clear", tooltip = "{{i18n.ui.delete}}") { width = 17px; height = 17px; icon (src = "trash") { width = 6px; height = 6px; color = "{{= vars.d_danger}}" } }
                      }
                    }
                    column (if = "{{= soundControl.customTnt && (soundControl.tntFusePreset=='custom' || soundControl.tntExplodePreset=='custom')}}") { width = 100%; gap = 3px
                      text "{{i18n.field.soundControl.customTntSoundId}}" (style = "nc-caption")
                      input (id = "soundControl.customTntSoundId", bind = "soundControl.customTntSoundId", maxlength = "96")
                    }
                    slider "{{i18n.field.soundControl.tntVolume}}" (id = "soundControl.tntVolume", if = "soundControl.customTnt", bind = "soundControl.tntVolume", min = "0", max = "2", step = ".05")
                    slider "{{i18n.field.soundControl.tntPitch}}" (id = "soundControl.tntPitch", if = "soundControl.customTnt", bind = "soundControl.tntPitch", min = ".5", max = "2", step = ".05")
                    toggle "{{i18n.field.soundControl.tntCountdownTicks}}" (id = "soundControl.tntCountdownTicks", if = "soundControl.customTnt", bind = "soundControl.tntCountdownTicks", visual = "compact")
                    button "{{i18n.soundControl.preview_tnt}}" (id = "sound-test-tnt-btn", if = "soundControl.customTnt", style = "nc-btn", action = "sound-test-tnt") { height = 22px; fontSize = 6.8px }
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.soundControl.group.mention}}" (style = "nc-section")
                    toggle "{{i18n.field.soundControl.chatMention}}" (id = "soundControl.chatMention", bind = "soundControl.chatMention", visual = "compact")
                    choice "{{i18n.field.soundControl.mentionPreset}}" (id = "soundControl.mentionPreset", if = "soundControl.chatMention", bind = "soundControl.mentionPreset", options = "note_pling|experience|amethyst|bell|chime|levelup", option-labels = "{{i18n.choice.soundPreset.note_pling}}|{{i18n.choice.soundPreset.experience}}|{{i18n.choice.soundPreset.amethyst}}|{{i18n.choice.soundPreset.bell}}|{{i18n.choice.soundPreset.chime}}|{{i18n.choice.soundPreset.levelup}}")
                    slider "{{i18n.field.soundControl.mentionVolume}}" (id = "soundControl.mentionVolume", if = "soundControl.chatMention", bind = "soundControl.mentionVolume", min = "0", max = "2", step = ".05")
                    slider "{{i18n.field.soundControl.mentionPitch}}" (id = "soundControl.mentionPitch", if = "soundControl.chatMention", bind = "soundControl.mentionPitch", min = ".5", max = "2", step = ".05")
                    toggle "{{i18n.field.soundControl.mentionHighlight}}" (id = "soundControl.mentionHighlight", if = "soundControl.chatMention", bind = "soundControl.mentionHighlight", visual = "compact")
                    column (if = "soundControl.chatMention") { width = 100%; gap = 3px
                      text "{{i18n.field.soundControl.mentionKeywords}}" (style = "nc-caption")
                      input (id = "soundControl.mentionKeywords", bind = "soundControl.mentionKeywords", maxlength = "96")
                    }
                    button "{{i18n.soundControl.preview_mention}}" (id = "sound-test-mention-btn", if = "soundControl.chatMention", style = "nc-btn", action = "sound-test-mention") { height = 22px; fontSize = 6.8px }
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.soundControl.group.global}}" (style = "nc-section")
                    slider "{{i18n.field.soundControl.explosionVolume}}" (id = "soundControl.explosionVolume", bind = "soundControl.explosionVolume", min = "0", max = "1.5", step = ".05")
                    slider "{{i18n.field.soundControl.totemVolume}}" (id = "soundControl.totemVolume", bind = "soundControl.totemVolume", min = "0", max = "1.5", step = ".05")
                    slider "{{i18n.field.soundControl.weatherVolume}}" (id = "soundControl.weatherVolume", bind = "soundControl.weatherVolume", min = "0", max = "1.5", step = ".05")
                    slider "{{i18n.field.soundControl.portalBeaconVolume}}" (id = "soundControl.portalBeaconVolume", bind = "soundControl.portalBeaconVolume", min = "0", max = "1.5", step = ".05")
                  }
                }
                column (if = "module.id=tapeMouse", style = "nc-controls") {
                  panel (style = "nc-sub") {
                    text "{{i18n.tapeMouse.group.action}}" (style = "nc-section")
                    choice "{{i18n.field.tapeMouse.action}}" (id = "tapeMouse.action", bind = "tapeMouse.action", options = "attack|use|forward|jump|sneak|sprint|drop|custom", option-labels = "{{i18n.choice.tapeMouse.action.attack}}|{{i18n.choice.tapeMouse.action.use}}|{{i18n.choice.tapeMouse.action.forward}}|{{i18n.choice.tapeMouse.action.jump}}|{{i18n.choice.tapeMouse.action.sneak}}|{{i18n.choice.tapeMouse.action.sprint}}|{{i18n.choice.tapeMouse.action.drop}}|{{i18n.choice.tapeMouse.action.custom}}")
                    button (id = "binding-tapeMouseKey", if = "tapeMouse.action=custom", action = "bind-key:tapeMouseKey", style = "nc-bind-row") {
                      icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
                      text "{{i18n.field.tapeMouse.customKey}}" { height = 100%; grow = 1; padding = 0px; fontSize = 7.1px; textOverflow = ellipsis }
                      text "{{tapeMouseKeyBindingLabel}}" (style = "nc-keycap")
                    }
                    text "{{i18n.ui.escape_cancels_delete_unbinds}}" (if = "{{= bindingCapture=='tapeMouseKey'}}", style = "nc-caption")
                    slider "{{i18n.field.tapeMouse.delayTicks}}" (id = "tapeMouse.delayTicks", bind = "tapeMouse.delayTicks", min = "0", max = "200", step = "1")
                    slider "{{i18n.field.tapeMouse.jitterTicks}}" (id = "tapeMouse.jitterTicks", if = "{{= tapeMouse.delayTicks>0}}", bind = "tapeMouse.jitterTicks", min = "0", max = "10", step = "1")
                    row (style = "nc-actions") {
                      button "{{i18n.tapeMouse.preset.hold}}" (style = "nc-pill", action = "set:tapeMouse.delayTicks:0") { borderColor = "{{= tapeMouse.delayTicks==0 ? vars.d_accent : vars.d_border}}" }
                      button "{{i18n.tapeMouse.preset.sword}}" (style = "nc-pill", action = "set:tapeMouse.delayTicks:12") { borderColor = "{{= tapeMouse.delayTicks==12 ? vars.d_accent : vars.d_border}}" }
                      button "{{i18n.tapeMouse.preset.axe}}" (style = "nc-pill", action = "set:tapeMouse.delayTicks:16") { borderColor = "{{= tapeMouse.delayTicks==16 ? vars.d_accent : vars.d_border}}" }
                      button "{{i18n.tapeMouse.preset.sec}}" (style = "nc-pill", action = "set:tapeMouse.delayTicks:20") { borderColor = "{{= tapeMouse.delayTicks==20 ? vars.d_accent : vars.d_border}}" }
                    }
                  }
                  panel (style = "nc-sub") {
                    text "{{i18n.tapeMouse.group.behavior}}" (style = "nc-section")
                    toggle "{{i18n.field.tapeMouse.workInBackground}}" (id = "tapeMouse.workInBackground", bind = "tapeMouse.workInBackground", visual = "compact")
                    toggle "{{i18n.field.tapeMouse.pauseInScreens}}" (id = "tapeMouse.pauseInScreens", bind = "tapeMouse.pauseInScreens", visual = "compact")
                    toggle "{{i18n.field.tapeMouse.stopOnDamage}}" (id = "tapeMouse.stopOnDamage", bind = "tapeMouse.stopOnDamage", visual = "compact")
                    toggle "{{i18n.field.tapeMouse.showHudIndicator}}" (id = "tapeMouse.showHudIndicator", bind = "tapeMouse.showHudIndicator", visual = "compact")
                    text "{{i18n.tapeMouse.cmd_hint}}" (style = "nc-caption") { height = 16px; textOverflow = wrap }
                  }
                }
                repeat (if = "module.hasSections", source = "moduleSections", as = "section", key = "{{section.id}}", style = "nc-controls") {
                  repeat (if = "{{= !section.collapsible && section.plain}}", source = "sectionControls", as = "control", key = "{{control.id}}", style = "nc-controls") {
                    toggle "{{control.label}}" (id = "{{control.id}}", if = "control.kind=toggle", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}", visual = "compact")
                    slider "{{control.label}}" (id = "{{control.id}}", if = "control.kind=slider", bind = "{{control.bind}}", min = "{{control.min}}", max = "{{control.max}}", step = "{{control.step}}", unit = "{{control.unit}}", tooltip = "{{control.tooltip}}")
                    column (if = "control.kind=input") { width = 100%; gap = 3px; text "{{control.label}}" (style = "nc-caption"); input (id = "{{control.id}}", bind = "{{control.bind}}", maxlength = "128") }
                    color "{{control.label}}" (id = "{{control.id}}", if = "control.kind=color", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}")
                    choice "{{control.label}}" (id = "{{control.id}}", if = "control.kind=choice", bind = "{{control.bind}}", options = "{{control.options}}", option-labels = "{{control.optionLabels}}", visual = "{{control.visual}}", tooltip = "{{control.tooltip}}")
                    button "{{control.label}}" (id = "{{control.id}}", if = "{{= control.kind=='button' && control.primary}}", style = "nc-btn nc-btn-primary", action = "{{control.action}}") { height = 24px; fontSize = 7px }
                    button "{{control.label}}" (id = "{{control.id}}", if = "{{= control.kind=='button' && !control.primary}}", style = "nc-btn", action = "{{control.action}}") { height = 22px; fontSize = 6.8px }
                  }
                  column (if = "{{= !section.collapsible && !section.plain && len(section.title)==0}}") { width = 100%; layout = column; gap = 6px; padding = 0px
                    repeat (source = "sectionControls", as = "control", key = "{{control.id}}") {
                      width = 100%; layout = column; gap = 6px; padding = 0px
                      toggle "{{control.label}}" (id = "{{control.id}}", if = "control.kind=toggle", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}", visual = "compact")
                      slider "{{control.label}}" (id = "{{control.id}}", if = "control.kind=slider", bind = "{{control.bind}}", min = "{{control.min}}", max = "{{control.max}}", step = "{{control.step}}", unit = "{{control.unit}}", tooltip = "{{control.tooltip}}")
                      column (if = "control.kind=input") { width = 100%; gap = 3px; text "{{control.label}}" (style = "nc-caption"); input (id = "{{control.id}}", bind = "{{control.bind}}", maxlength = "128") }
                      color "{{control.label}}" (id = "{{control.id}}", if = "control.kind=color", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}")
                      choice "{{control.label}}" (id = "{{control.id}}", if = "control.kind=choice", bind = "{{control.bind}}", options = "{{control.options}}", option-labels = "{{control.optionLabels}}", visual = "{{control.visual}}", tooltip = "{{control.tooltip}}")
                      button "{{control.label}}" (id = "{{control.id}}", if = "{{= control.kind=='button' && control.primary}}", style = "nc-btn nc-btn-primary", action = "{{control.action}}") { height = 24px; fontSize = 7px }
                      button "{{control.label}}" (id = "{{control.id}}", if = "{{= control.kind=='button' && !control.primary}}", style = "nc-btn", action = "{{control.action}}") { height = 22px; fontSize = 6.8px }
                    }
                  }
                  panel (if = "{{= !section.collapsible && !section.plain && len(section.title)>0}}", style = "nc-sub") {
                    text "{{section.title}}" (style = "nc-section")
                    repeat (source = "sectionControls", as = "control", key = "{{control.id}}") {
                      width = 100%; layout = column; gap = 6px; padding = 0px
                      toggle "{{control.label}}" (id = "{{control.id}}", if = "control.kind=toggle", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}", visual = "compact")
                      slider "{{control.label}}" (id = "{{control.id}}", if = "control.kind=slider", bind = "{{control.bind}}", min = "{{control.min}}", max = "{{control.max}}", step = "{{control.step}}", unit = "{{control.unit}}", tooltip = "{{control.tooltip}}")
                      column (if = "control.kind=input") { width = 100%; gap = 3px; text "{{control.label}}" (style = "nc-caption"); input (id = "{{control.id}}", bind = "{{control.bind}}", maxlength = "128") }
                      color "{{control.label}}" (id = "{{control.id}}", if = "control.kind=color", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}")
                      choice "{{control.label}}" (id = "{{control.id}}", if = "control.kind=choice", bind = "{{control.bind}}", options = "{{control.options}}", option-labels = "{{control.optionLabels}}", visual = "{{control.visual}}", tooltip = "{{control.tooltip}}")
                      button "{{control.label}}" (id = "{{control.id}}", if = "{{= control.kind=='button' && control.primary}}", style = "nc-btn nc-btn-primary", action = "{{control.action}}") { height = 24px; fontSize = 7px }
                      button "{{control.label}}" (id = "{{control.id}}", if = "{{= control.kind=='button' && !control.primary}}", style = "nc-btn", action = "{{control.action}}") { height = 22px; fontSize = 6.8px }
                    }
                  }
                  panel (if = "section.collapsible", id = "{{section.id}}", scope = "{{section.scope}}", selection-state = "expanded", style = "nc-sub") {
                    button (id = "{{section.headerId}}", action = "local-toggle:expanded", secondary-action = "local-toggle:expanded", tooltip = "{{section.desc}}") {
                      width = 100%; height = 24px; layout = absolute; padding = 0px; borderRadius = "{{= vars.r_ctrl}}"; background = #00000000
                      hover { background = #00000000 }
                      text "{{section.title}}" { position = absolute; x = 2px; y = 1px; width = "{{= max(0,boxWidth-20)}}"; height = 11px; fontSize = 7.6px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
                      text "{{section.desc}}" { position = absolute; x = 2px; y = 13px; width = "{{= max(0,boxWidth-20)}}"; height = 9px; fontSize = 6.1px; color = "{{= vars.d_muted}}" }
                      icon (src = "{{= local.expanded ? 'chevron-up' : 'chevron-down'}}") { position = absolute; right = 3px; y = 8px; width = 8px; height = 8px; color = "{{= vars.d_muted}}" }
                    }
                    rect (if = "local.expanded") { width = 100%; height = .55px; fill = "{{= vars.d_hairline}}" }
                    repeat (if = "local.expanded", source = "sectionControls", as = "control", key = "{{control.id}}", style = "nc-controls") {
                      padding = "1px 0px 1px 0px"; gap = 6px
                      toggle "{{control.label}}" (id = "{{control.id}}", if = "control.kind=toggle", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}", visual = "compact")
                      slider "{{control.label}}" (id = "{{control.id}}", if = "control.kind=slider", bind = "{{control.bind}}", min = "{{control.min}}", max = "{{control.max}}", step = "{{control.step}}", unit = "{{control.unit}}", tooltip = "{{control.tooltip}}")
                      column (if = "control.kind=input") { width = 100%; gap = 3px; text "{{control.label}}" (style = "nc-caption"); input (id = "{{control.id}}", bind = "{{control.bind}}", maxlength = "128") }
                      color "{{control.label}}" (id = "{{control.id}}", if = "control.kind=color", bind = "{{control.bind}}", tooltip = "{{control.tooltip}}")
                      choice "{{control.label}}" (id = "{{control.id}}", if = "control.kind=choice", bind = "{{control.bind}}", options = "{{control.options}}", option-labels = "{{control.optionLabels}}", visual = "{{control.visual}}", tooltip = "{{control.tooltip}}")
                    }
                  }
                }
                repeat (if = "{{= !module.hasSections && module.id!='waypoints' && module.id!='nametags' && module.id!='viewmodel' && module.id!='replay' && module.id!='tooltips' && module.id!='minimap' && module.id!='worldMap' && module.id!='soundControl' && module.id!='tapeMouse'}}", source = "controls", as = "control", key = "{{control.bind}}", style = "nc-controls") {
                  toggle "{{control.label}}" (id = "{{control.bind}}", if = "control.kind=toggle", bind = "{{control.bind}}", visual = "compact")
                  slider "{{control.label}}" (id = "{{control.bind}}", if = "control.kind=slider", bind = "{{control.bind}}", min = "{{control.min}}", max = "{{control.max}}", step = "{{control.step}}", unit = "{{control.unit}}")
                  column (if = "control.kind=input") { width = 100%; gap = 3px; text "{{control.label}}" (style = "nc-caption"); input (id = "{{control.bind}}", bind = "{{control.bind}}", maxlength = "128") }
                  color "{{control.label}}" (id = "{{control.bind}}", if = "control.kind=color", bind = "{{control.bind}}")
                  choice "{{control.label}}" (id = "{{control.bind}}", if = "control.kind=choice", bind = "{{control.bind}}", options = "{{control.options}}", option-labels = "{{control.optionLabels}}", visual = "{{control.visual}}")
                }
          }
        }
      }
    }

    panel (id = "cosmetics-page", if = "page=cosmetics") {
      let cos-stage-w = "boxWidth >= 340 ? min(180, round(boxWidth * .33)) : max(0, boxWidth - 24)"
      let cos-right-x = "boxWidth >= 340 ? vars.cos_stage_w + 22 : 12"
      let cos-right-w = "boxWidth >= 340 ? max(0, boxWidth - vars.cos_stage_w - 34) : max(0, boxWidth - 24)"
      position = absolute; x = 0px; y = "{{= vars.m_hdr_h}}"; width = 100%; height = "{{= max(0,boxHeight-vars.m_hdr_h)}}"; layout = absolute
      animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 150ms; exitDuration = 0ms; easing = "spring-gentle"

      panel (id = "cosmetics-stage") {
        position = absolute; x = 10px; y = 8px; width = "{{= vars.cos_stage_w}}"; height = "{{= boxWidth >= 340 ? max(0, boxHeight - 16) : 132}}"
        layout = absolute; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_card}}"; borderWidth = .6px; borderColor = "{{= vars.d_well_border}}"
        rect { position = absolute; x = 1px; y = 1px; width = "{{= max(0,boxWidth-2)}}"; height = "{{= max(0,boxHeight-2)}}"; radius = "{{= max(0,vars.r_card-1)}}"; fill = "{{= alphaColor(vars.d_text,.015)}}" }
        text "{{= ui.cosmeticsTab=='skins' ? cosmeticsSkinSummary : ui.cosmeticsTab=='weapons' ? cosmeticsWeaponSummary : ui.cosmeticsTab=='spheres' ? cosmeticsSpheresSummary : cosmeticsCapeSummary}}" (id = "cosmetics-stage-status") { position = absolute; x = 9px; y = 9px; width = "{{= max(0, boxWidth - 60)}}"; height = 11px; fontSize = 6.2px; fontFamily = studio-sans-medium; color = "{{= vars.d_muted}}" }
        button (id = "cosmetics-auto-btn", action = "cosmetics-auto", style = "nc-mini-icon", tooltip = "{{i18n.cosmetics.auto}}") { position = absolute; right = 29px; y = 6px; borderColor = "{{= previewAuto ? vars.t_ring : vars.d_border}}"; icon (src = "motion") { width = 9px; height = 9px; color = "{{= previewAuto ? vars.d_text : vars.d_muted}}" } }
        button (id = "cosmetics-reset-btn", action = "cosmetics-reset", style = "nc-mini-icon", tooltip = "{{i18n.cosmetics.reset}}") { position = absolute; right = 7px; y = 6px; icon (src = "reset") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" } }
        player-preview (id = "player-showcase") { position = absolute; x = 4px; y = 24px; width = "{{= max(0, boxWidth - 8)}}"; height = "{{= max(0, boxHeight - 58)}}" }
        row (id = "cosmetics-stage-model") { position = absolute; x = 8px; bottom = 7px; width = "{{= max(0, boxWidth - 16)}}"; height = 20px; layout = row; gap = 2px; padding = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
          button "{{i18n.cosmetics.model.auto}}" (style = "nc-filter", action = "cosmetics-skin-model:auto") { height = 16px; borderWidth = "{{= cosmetics.skinModel=='auto' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= cosmetics.skinModel=='auto' ? vars.t_on_solid : '#00000000'}}"; color = "{{= cosmetics.skinModel=='auto' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.cosmetics.model.classic}}" (style = "nc-filter", action = "cosmetics-skin-model:classic") { height = 16px; borderWidth = "{{= cosmetics.skinModel=='classic' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= cosmetics.skinModel=='classic' ? vars.t_on_solid : '#00000000'}}"; color = "{{= cosmetics.skinModel=='classic' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.cosmetics.model.slim}}" (style = "nc-filter", action = "cosmetics-skin-model:slim") { height = 16px; borderWidth = "{{= cosmetics.skinModel=='slim' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= cosmetics.skinModel=='slim' ? vars.t_on_solid : '#00000000'}}"; color = "{{= cosmetics.skinModel=='slim' ? vars.d_text : vars.d_muted}}" }
        }
      }

      column (id = "cosmetics-studio") { position = absolute; x = "{{= vars.cos_right_x}}"; y = "{{= boxWidth >= 340 ? 8 : 148}}"; width = "{{= vars.cos_right_w}}"; height = "{{= boxWidth >= 340 ? max(0, boxHeight - 16) : max(0, boxHeight - 156)}}"; layout = column; gap = 5px; padding = 0px
        row (id = "cosmetics-tabs") { width = 100%; height = 22px; layout = row; gap = 2px; padding = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .55px; borderColor = "{{= vars.d_border}}"
          button "{{i18n.cosmetics.tab.capes}}" (id = "cosmetics-tab-capes", style = "nc-seg-tab", action = "ui-set:cosmeticsTab:capes") { fontSize = 6.7px; borderWidth = "{{= ui.cosmeticsTab=='capes' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= ui.cosmeticsTab=='capes' ? vars.t_on_solid : '#00000000'}}"; color = "{{= ui.cosmeticsTab=='capes' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.cosmetics.tab.skins}}" (id = "cosmetics-tab-skins", style = "nc-seg-tab", action = "ui-set:cosmeticsTab:skins") { fontSize = 6.7px; borderWidth = "{{= ui.cosmeticsTab=='skins' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= ui.cosmeticsTab=='skins' ? vars.t_on_solid : '#00000000'}}"; color = "{{= ui.cosmeticsTab=='skins' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.cosmetics.tab.weapons}}" (id = "cosmetics-tab-weapons", style = "nc-seg-tab", action = "ui-set:cosmeticsTab:weapons") { fontSize = 6.7px; borderWidth = "{{= ui.cosmeticsTab=='weapons' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= ui.cosmeticsTab=='weapons' ? vars.t_on_solid : '#00000000'}}"; color = "{{= ui.cosmeticsTab=='weapons' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.cosmetics.tab.spheres}}" (id = "cosmetics-tab-spheres", if = "hwhelper.enabled", style = "nc-seg-tab", action = "ui-set:cosmeticsTab:spheres") { fontSize = 6.7px; borderWidth = "{{= ui.cosmeticsTab=='spheres' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= ui.cosmeticsTab=='spheres' ? vars.t_on_solid : '#00000000'}}"; color = "{{= ui.cosmeticsTab=='spheres' ? vars.d_text : vars.d_muted}}" }
        }
        row (if = "{{= cosmeticsError!='' || cosmeticsLoading}}") { width = 100%; height = 16px; padding = "0px 7px"; background = "{{= cosmeticsError!='' ? '#E5565624' : alphaColor(vars.d_accent,.12)}}"; borderRadius = "{{= vars.r_sm}}"; align = center
          text "{{= cosmeticsError!='' ? cosmeticsError : i18n.cosmetics.status.loading}}" { width = 100%; height = 10px; fontSize = 6.4px; color = "{{= cosmeticsError!='' ? vars.d_danger : vars.d_text}}" }
        }

        column (id = "cosmetics-capes-pane", if = "ui.cosmeticsTab=='capes'") { width = 100%; height = 0px; grow = 1; layout = column; gap = 4px; padding = 0px; animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 160ms
          row { width = 100%; height = 20px; layout = row; gap = 5px
            button "{{i18n.cosmetics.cape_default}}" (id = "cosmetics-cape-default", style = "nc-pill", action = "cosmetics-cape-reset") { height = 20px; borderColor = "{{= cosmetics.capeMode=='default' ? vars.d_accent : vars.d_border}}"; background = "{{= cosmetics.capeMode=='default' ? alphaColor(vars.d_accent,.12) : vars.d_pill_bg}}"; color = "{{= cosmetics.capeMode=='default' ? vars.d_text : vars.d_muted}}" }
            button "{{i18n.cosmetics.cape_disable}}" (id = "cosmetics-cape-disable", style = "nc-pill", action = "cosmetics-cape-none") { height = 20px; borderColor = "{{= cosmetics.capeMode=='none' ? vars.d_accent : vars.d_border}}"; background = "{{= cosmetics.capeMode=='none' ? alphaColor(vars.d_accent,.12) : vars.d_pill_bg}}"; color = "{{= cosmetics.capeMode=='none' ? vars.d_text : vars.d_muted}}" }
          }
          panel (if = "officialCapesEnabled") { width = 100%; height = 20px; layout = absolute
            input (id = "cosmetics-cape-search", bind = "ui.cosmeticsCapeQuery", placeholder = "{{i18n.cosmetics.search_capes}}", maxlength = "64") { position = absolute; x = 0px; y = 0px; width = 100%; height = 20px; padding = "0px 8px 0px 22px"; fontSize = 6.7px; borderRadius = "{{= vars.r_ctrl}}" }
            icon (src = "search") { position = absolute; x = 7px; y = 5.5px; width = 8.5px; height = 8.5px; color = "{{= vars.d_muted}}" }
          }
          row (if = "officialCapesEnabled") { width = 100%; height = 19px; layout = row; gap = 2px; padding = 1.5px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
            button "{{i18n.cosmetics.filter.all}}" (style = "nc-filter", action = "ui-set:cosmeticsCapeFilter:all") { height = 16px; background = "{{= ui.cosmeticsCapeFilter=='all' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.cosmeticsCapeFilter=='all' ? vars.d_text : vars.d_muted}}" }
            button "{{i18n.cosmetics.filter.events}}" (style = "nc-filter", action = "ui-set:cosmeticsCapeFilter:events") { height = 16px; background = "{{= ui.cosmeticsCapeFilter=='events' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.cosmeticsCapeFilter=='events' ? vars.d_text : vars.d_muted}}" }
            button "{{i18n.cosmetics.filter.milestones}}" (style = "nc-filter", action = "ui-set:cosmeticsCapeFilter:milestones") { height = 16px; background = "{{= ui.cosmeticsCapeFilter=='milestones' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.cosmeticsCapeFilter=='milestones' ? vars.d_text : vars.d_muted}}" }
            button "{{i18n.cosmetics.filter.mojang}}" (style = "nc-filter", action = "ui-set:cosmeticsCapeFilter:mojang") { height = 16px; background = "{{= ui.cosmeticsCapeFilter=='mojang' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.cosmeticsCapeFilter=='mojang' ? vars.d_text : vars.d_muted}}" }
            button "{{i18n.cosmetics.filter.special}}" (style = "nc-filter", action = "ui-set:cosmeticsCapeFilter:special") { height = 16px; background = "{{= ui.cosmeticsCapeFilter=='special' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.cosmeticsCapeFilter=='special' ? vars.d_text : vars.d_muted}}" }
          }
          column (id = "cosmetics-cape-scroll", if = "officialCapesEnabled") { width = 100%; height = 0px; grow = 1; layout = column; gap = 5px; overflow = scroll; scrollbarWidth = 2px; scrollStep = 34px; scrollDuration = 180ms
            text "{{i18n.cosmetics.cape_empty}}" (if = "cosmeticsCapesEmpty", style = "nc-caption") { width = 100%; height = 24px; textAlign = center }
            repeat (source = "officialCapes", as = "cape", key = "{{cape.id}}", style = "nc-cape-grid") {
              button (id = "cape-card-{{cape.id}}", style = "nc-cape-card", action = "cosmetics-cape-select:{{cape.id}}") {
                borderColor = "{{= cape.selected ? vars.d_accent : vars.d_border}}"
                background = "{{= cape.selected ? vars.d_raised_hi : vars.d_raised}}"
                rect { position = absolute; x = 4px; y = 4px; width = 28px; height = 38px; radius = "{{= vars.r_sm}}"; fill = "{{= cape.selected ? alphaColor(vars.d_accent,.12) : vars.d_well}}" }
                cape-preview (source = "{{cape.id}}") { position = absolute; x = 5px; y = 4.5px; width = 26px; height = 37px }
                text "{{cape.name}}" { position = absolute; x = 36px; y = 10px; width = "{{= max(0, boxWidth - 42)}}"; height = 12px; fontSize = 7px; fontFamily = studio-sans-medium }
                text "{{cape.year}}" { position = absolute; x = 36px; y = 25px; width = "{{= max(0, boxWidth - 42)}}"; height = 9px; fontFamily = geist-mono; fontSize = 5.6px; color = "{{= cape.selected ? vars.d_text : vars.d_muted}}" }
              }
            }
          }
          panel (id = "cosmetics-custom-cape-bar", style = "nc-card") { padding = "5px 7px"; gap = 3px; borderRadius = "{{= vars.r_card}}"
            row { width = 100%; height = 15px; layout = row; align = center; gap = 4px
              text "{{i18n.cosmetics.custom_cape_title}}" { grow = 1; height = 11px; fontSize = 6.7px; fontFamily = studio-sans-medium }
              button "{{i18n.cosmetics.browse_file}}" (id = "cosmetics-cape-browse-btn", style = "nc-btn nc-btn-primary", action = "cosmetics-cape-browse") { grow = 0; width = 58px; height = 15px; padding = "0px 7px"; fontSize = 6px; borderRadius = "{{= vars.r_sm}}" }
            }
            row { width = 100%; height = 20px; layout = row; gap = 4px
              input (id = "cosmetics-cape-path-input", bind = "ui.cosmeticsCapePathDraft", placeholder = "{{i18n.cosmetics.path_placeholder}}", maxlength = "512") { grow = 1; height = 20px; fontSize = 6.4px }
              button "{{i18n.ui.apply}}" (id = "cosmetics-cape-path-btn", style = "nc-btn", action = "cosmetics-cape-path") { grow = 0; width = 54px; height = 20px; padding = "0px 8px"; fontSize = 6.4px }
            }
          }
        }

        column (id = "cosmetics-skins-pane", if = "ui.cosmeticsTab=='skins'") { width = 100%; height = 0px; grow = 1; layout = column; gap = 7px; padding = 0px; overflow = scroll; scrollbarWidth = 2px; scrollStep = 34px; scrollDuration = 180ms; animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 160ms
          panel (id = "cosmetics-nick-card", style = "nc-card") { padding = "9px 10px"; gap = 6px
            text "{{i18n.cosmetics.skin_nick_title}}" { height = 11px; fontSize = 7.6px; fontFamily = studio-sans-medium }
            text "{{i18n.cosmetics.skin_nick_hint}}" (style = "nc-caption")
            row { width = 100%; height = 24px; layout = row; gap = 5px
              input (id = "cosmetics-nick-input", bind = "ui.cosmeticsNickDraft", placeholder = "{{i18n.cosmetics.nick_placeholder}}", maxlength = "16") { grow = 1; height = 24px; fontSize = 7px }
              button "{{i18n.ui.apply}}" (id = "cosmetics-nick-apply", style = "nc-btn nc-btn-primary", action = "cosmetics-skin-nick") { grow = 0; width = 60px; height = 24px; padding = "0px 10px"; fontSize = 6.9px }
            }
          }
          panel (id = "cosmetics-custom-skin-card", style = "nc-card") { padding = "9px 10px"; gap = 6px
            text "{{i18n.cosmetics.custom_skin_title}}" { height = 11px; fontSize = 7.6px; fontFamily = studio-sans-medium }
            text "{{i18n.cosmetics.custom_skin_hint}}" (style = "nc-caption")
            row { width = 100%; height = 23px; layout = row; gap = 5px
              button "{{i18n.cosmetics.browse_file}}" (id = "cosmetics-skin-browse-btn", style = "nc-btn nc-btn-primary", action = "cosmetics-skin-browse") { grow = 1; height = 23px; fontSize = 6.9px }
              button "{{i18n.cosmetics.skin_reset}}" (id = "cosmetics-skin-reset-btn", style = "nc-btn", action = "cosmetics-skin-reset") { grow = 1; height = 23px; fontSize = 6.9px; borderColor = "{{= cosmetics.skinMode=='default' ? vars.d_accent : vars.d_border_hi}}" }
            }
            row { width = 100%; height = 23px; layout = row; gap = 5px
              input (id = "cosmetics-skin-path-input", bind = "ui.cosmeticsSkinPathDraft", placeholder = "{{i18n.cosmetics.path_placeholder}}", maxlength = "512") { grow = 1; height = 23px; fontSize = 6.6px }
              button "{{i18n.ui.apply}}" (id = "cosmetics-skin-path-btn", style = "nc-btn", action = "cosmetics-skin-path") { grow = 0; width = 58px; height = 23px; padding = "0px 9px"; fontSize = 6.8px }
            }
          }
          panel (id = "cosmetics-model-card", style = "nc-card") { padding = "9px 10px"; gap = 6px
            text "{{i18n.cosmetics.model_title}}" { height = 11px; fontSize = 7.6px; fontFamily = studio-sans-medium }
            row { width = 100%; height = 23px; layout = row; gap = 4px
              button "{{i18n.cosmetics.model.auto}}" (style = "nc-pill", action = "cosmetics-skin-model:auto") { height = 23px; borderColor = "{{= cosmetics.skinModel=='auto' ? vars.d_accent : vars.d_border}}"; background = "{{= cosmetics.skinModel=='auto' ? alphaColor(vars.d_accent,.14) : vars.d_pill_bg}}"; color = "{{= cosmetics.skinModel=='auto' ? vars.d_text : vars.d_muted}}" }
              button "{{i18n.cosmetics.model.classic}}" (style = "nc-pill", action = "cosmetics-skin-model:classic") { height = 23px; borderColor = "{{= cosmetics.skinModel=='classic' ? vars.d_accent : vars.d_border}}"; background = "{{= cosmetics.skinModel=='classic' ? alphaColor(vars.d_accent,.14) : vars.d_pill_bg}}"; color = "{{= cosmetics.skinModel=='classic' ? vars.d_text : vars.d_muted}}" }
              button "{{i18n.cosmetics.model.slim}}" (style = "nc-pill", action = "cosmetics-skin-model:slim") { height = 23px; borderColor = "{{= cosmetics.skinModel=='slim' ? vars.d_accent : vars.d_border}}"; background = "{{= cosmetics.skinModel=='slim' ? alphaColor(vars.d_accent,.14) : vars.d_pill_bg}}"; color = "{{= cosmetics.skinModel=='slim' ? vars.d_text : vars.d_muted}}" }
            }
          }
        }

        column (id = "cosmetics-weapons-pane", if = "ui.cosmeticsTab=='weapons'") { width = 100%; height = 0px; grow = 1; layout = column; gap = 6px; padding = 0px; overflow = scroll; scrollbarWidth = 2px; scrollStep = 34px; scrollDuration = 180ms; animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 160ms
          row { width = 100%; height = 22px; layout = row; gap = 5px
            button "{{i18n.cosmetics.weapon_none}}" (id = "cosmetics-weapon-reset", style = "nc-pill", action = "cosmetics-weapon-reset") { borderColor = "{{= cosmetics.weaponMode=='none' ? vars.d_accent : vars.d_border}}"; background = "{{= cosmetics.weaponMode=='none' ? alphaColor(vars.d_accent,.12) : vars.d_pill_bg}}"; color = "{{= cosmetics.weaponMode=='none' ? vars.d_text : vars.d_muted}}" }
          }
          text "{{i18n.cosmetics.weapon_materials_title}}" { height = 10px; fontSize = 6.7px; fontFamily = studio-sans-medium; color = "{{= vars.d_muted}}" }
          repeat (source = "cosmeticWeaponMaterials", as = "mat", key = "{{mat.id}}", style = "nc-cape-grid") {
            button (id = "weapon-mat-{{mat.id}}", style = "nc-cape-card", action = "cosmetics-weapon-material:{{mat.id}}") {
              height = 36px
              borderColor = "{{= mat.selected ? vars.d_accent : vars.d_border}}"
              background = "{{= mat.selected ? vars.d_raised_hi : vars.d_raised}}"
              rect { position = absolute; x = 4px; y = 4px; width = 28px; height = 28px; radius = "{{= vars.r_sm}}"; fill = "{{= mat.selected ? alphaColor(vars.d_accent,.14) : vars.d_well}}" }
              cape-preview (source = "{{mat.previewSource}}") { position = absolute; x = 5px; y = 5px; width = 26px; height = 26px }
              text "{{mat.name}}" { position = absolute; x = 37px; y = 8px; width = "{{= max(0, boxWidth - 43)}}"; height = 10px; fontSize = 6.7px; fontFamily = studio-sans-medium; color = "{{= mat.selected ? vars.d_text : vars.d_muted}}" }
              rect { position = absolute; x = 37px; y = 22px; width = 12px; height = 3.5px; radius = 1.75px; fill = "{{= mat.primary}}" }
              rect { position = absolute; x = 51px; y = 22px; width = 8px; height = 3.5px; radius = 1.75px; fill = "{{= mat.secondary}}" }
            }
          }
          text "{{i18n.cosmetics.weapon_shapes_title}}" { height = 10px; fontSize = 6.7px; fontFamily = studio-sans-medium; color = "{{= vars.d_muted}}" }
          repeat (source = "cosmeticWeapons", as = "model", key = "{{model.id}}", style = "nc-cape-grid") {
            button (id = "weapon-card-{{model.id}}", style = "nc-cape-card", action = "cosmetics-weapon-select:{{model.id}}") {
              height = 48px
              borderColor = "{{= model.selected ? vars.d_accent : vars.d_border}}"
              background = "{{= model.selected ? vars.d_raised_hi : vars.d_raised}}"
              rect { position = absolute; x = 4px; y = 4px; width = 34px; height = 40px; radius = "{{= vars.r_sm}}"; fill = "{{= model.selected ? alphaColor(vars.d_accent,.12) : vars.d_well}}" }
              cape-preview (source = "{{model.previewSource}}") { position = absolute; x = 5px; y = 4.5px; width = 32px; height = 39px }
              text "{{model.name}}" { position = absolute; x = 42px; y = 11px; width = "{{= max(0, boxWidth - 48)}}"; height = 11px; fontSize = 6.9px; fontFamily = studio-sans-medium }
              text "{{model.subtitle}}" { position = absolute; x = 42px; y = 25px; width = "{{= max(0, boxWidth - 48)}}"; height = 10px; fontSize = 5.6px; color = "{{= vars.d_muted}}" }
            }
          }
          panel (id = "cosmetics-weapon-options", style = "nc-card") { padding = "8px 9px"; gap = 6px
            text "{{i18n.cosmetics.weapon_target_title}}" { height = 10px; fontSize = 6.8px; fontFamily = studio-sans-medium }
            row { width = 100%; height = 21px; layout = row; gap = 2px; padding = 1.5px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
              button "{{i18n.cosmetics.weapon_target.swords}}" (style = "nc-filter", action = "cosmetics-weapon-target:swords") { borderWidth = "{{= cosmetics.weaponTarget=='swords' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= cosmetics.weaponTarget=='swords' ? vars.t_on_solid : '#00000000'}}"; color = "{{= cosmetics.weaponTarget=='swords' ? vars.d_text : vars.d_muted}}" }
              button "{{i18n.cosmetics.weapon_target.weapons}}" (style = "nc-filter", action = "cosmetics-weapon-target:weapons") { borderWidth = "{{= cosmetics.weaponTarget=='weapons' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= cosmetics.weaponTarget=='weapons' ? vars.t_on_solid : '#00000000'}}"; color = "{{= cosmetics.weaponTarget=='weapons' ? vars.d_text : vars.d_muted}}" }
              button "{{i18n.cosmetics.weapon_target.tools}}" (style = "nc-filter", action = "cosmetics-weapon-target:tools") { borderWidth = "{{= cosmetics.weaponTarget=='tools' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= cosmetics.weaponTarget=='tools' ? vars.t_on_solid : '#00000000'}}"; color = "{{= cosmetics.weaponTarget=='tools' ? vars.d_text : vars.d_muted}}" }
              button "{{i18n.cosmetics.weapon_target.all}}" (style = "nc-filter", action = "cosmetics-weapon-target:all") { borderWidth = "{{= cosmetics.weaponTarget=='all' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= cosmetics.weaponTarget=='all' ? vars.t_on_solid : '#00000000'}}"; color = "{{= cosmetics.weaponTarget=='all' ? vars.d_text : vars.d_muted}}" }
            }
            slider "{{i18n.cosmetics.weapon_scale}}" (id = "cosmetics.weaponScale", bind = "cosmetics.weaponScale", min = "0.4", max = "2.0", step = "0.05")
            toggle "{{i18n.cosmetics.weapon_first_person}}" (id = "cosmetics.weaponFirstPerson", bind = "cosmetics.weaponFirstPerson", visual = "compact")
            toggle "{{i18n.cosmetics.weapon_third_person}}" (id = "cosmetics.weaponThirdPerson", bind = "cosmetics.weaponThirdPerson", visual = "compact")
            column (if = "cosmetics.weaponMode=='custom'") { width = 100%; layout = column; gap = 5px
              row { width = 100%; height = 20px; layout = row; align = center; gap = 5px
                button (style = "nc-swatch", action = "cosmetics-weapon-color:#38BDF8") { background = #38BDF8FF }
                button (style = "nc-swatch", action = "cosmetics-weapon-color:#EF4444") { background = #EF4444FF }
                button (style = "nc-swatch", action = "cosmetics-weapon-color:#22C55E") { background = #22C55EFF }
                button (style = "nc-swatch", action = "cosmetics-weapon-color:#A855F7") { background = #A855F7FF }
                button (style = "nc-swatch", action = "cosmetics-weapon-color:#FBBF24") { background = #FBBF24FF }
                button (style = "nc-swatch", action = "cosmetics-weapon-color:#EC4899") { background = #EC4899FF }
                button (style = "nc-swatch", action = "cosmetics-weapon-color:#F8FAFC") { background = #F8FAFCFF }
              }
              color "{{i18n.cosmetics.weapon_color}}" (id = "cosmetics.weaponColor", bind = "cosmetics.weaponColor")
            }
          }
          panel (id = "cosmetics-custom-weapon-card", style = "nc-card") { padding = "8px 9px"; gap = 5px
            row { width = 100%; height = 14px; layout = row; align = center; gap = 4px
              text "{{i18n.cosmetics.custom_weapon_title}}" { grow = 1; height = 11px; fontSize = 6.9px; fontFamily = studio-sans-medium }
              button "{{i18n.cosmetics.browse_model}}" (id = "cosmetics-weapon-browse-btn", style = "nc-btn nc-btn-primary", action = "cosmetics-weapon-browse") { grow = 0; width = 74px; height = 17px; padding = "0px 7px"; fontSize = 6.1px; borderRadius = "{{= vars.r_sm}}" }
            }
            text "{{i18n.cosmetics.custom_weapon_hint}}" (style = "nc-caption")
            row { width = 100%; height = 22px; layout = row; gap = 4px
              input (id = "cosmetics-weapon-path-input", bind = "ui.cosmeticsWeaponPathDraft", placeholder = "{{i18n.cosmetics.model_path_placeholder}}", maxlength = "512") { grow = 1; height = 22px; fontSize = 6.5px }
              button "{{i18n.ui.apply}}" (id = "cosmetics-weapon-path-btn", style = "nc-btn", action = "cosmetics-weapon-path") { grow = 0; width = 54px; height = 22px; padding = "0px 8px"; fontSize = 6.5px }
            }
          }
        }

        column (id = "cosmetics-spheres-pane", if = "{{= ui.cosmeticsTab=='spheres' && hwhelper.enabled}}") { width = 100%; height = 0px; grow = 1; layout = column; gap = 6px; padding = 0px; overflow = scroll; scrollbarWidth = 2px; scrollStep = 34px; scrollDuration = 180ms; animateEnter = true; enterOpacity = 0%; enterOffsetY = 3px; enterDuration = 160ms
          panel (id = "cosmetics-spheres-header", style = "nc-card") { padding = "7px 9px"; gap = 5px
            toggle "{{i18n.cosmetics.spheres_master}}" (id = "cosmetics.spheresEnabled", bind = "cosmetics.spheresEnabled", visual = "compact")
            row { width = 100%; height = 20px; layout = row; gap = 5px
              button "{{i18n.cosmetics.spheres_enable_all}}" (id = "cosmetics-spheres-enable-all", style = "nc-pill", action = "cosmetics-spheres-enable-all") { height = 20px; color = "{{= vars.d_text}}" }
              button "{{i18n.cosmetics.spheres_disable_all}}" (id = "cosmetics-spheres-disable-all", style = "nc-pill", action = "cosmetics-spheres-disable-all") { height = 20px; color = "{{= vars.d_muted}}" }
            }
          }
          text "{{i18n.cosmetics.spheres_list_title}}" { height = 10px; fontSize = 6.5px; fontFamily = studio-sans-medium; color = "{{= vars.d_muted}}" }
          repeat (source = "cosmeticSpheres", as = "sphere", key = "{{sphere.id}}", style = "nc-cape-grid") {
            panel (id = "sphere-wrap-{{sphere.id}}") {
              width = 100%; height = 52px; layout = absolute; padding = 0px; animateLayout = false
              button (id = "sphere-card-{{sphere.id}}", style = "nc-cape-card", action = "cosmetics-sphere-select:{{sphere.id}}", secondary-action = "cosmetics-sphere-toggle:{{sphere.id}}") {
                position = absolute; x = 0px; y = 0px; width = 100%; height = 52px
                borderColor = "{{= sphere.selected ? vars.d_accent : (sphere.enabled ? vars.d_border : alphaColor(vars.d_border,.55))}}"
                background = "{{= sphere.selected ? vars.d_raised_hi : vars.d_raised}}"
                rect { position = absolute; x = 4px; y = 5px; width = 38px; height = 42px; radius = "{{= vars.r_sm}}"; fill = "{{= sphere.selected ? alphaColor(vars.d_accent,.14) : vars.d_well}}" }
                cape-preview (source = "{{sphere.previewSource}}") { position = absolute; x = 5px; y = 6px; width = 36px; height = 40px }
                text "{{sphere.name}}" { position = absolute; x = 46px; y = 7px; width = "{{= max(0, boxWidth - 82)}}"; height = 11px; fontSize = 6.7px; fontFamily = studio-sans-medium; color = "{{= sphere.enabled ? vars.d_text : vars.d_muted}}" }
                text "{{sphere.subtitle}}" { position = absolute; x = 46px; y = 21px; width = "{{= max(0, boxWidth - 52)}}"; height = 10px; fontSize = 5.4px; color = "{{= vars.d_muted}}" }
                rect { position = absolute; x = 46px; y = 37px; width = 14px; height = 3.5px; radius = 1.75px; fill = "{{= sphere.primary}}" }
                rect { position = absolute; x = 62px; y = 37px; width = 8px; height = 3.5px; radius = 1.75px; fill = "{{= sphere.secondary}}" }
                rect (if = "sphere.custom") { position = absolute; x = 74px; y = 37px; width = 3.5px; height = 3.5px; radius = 1.75px; fill = "{{= vars.d_accent}}" }
              }
              button "{{= sphere.enabled ? i18n.cosmetics.sphere_on : i18n.cosmetics.sphere_off}}" (id = "sphere-toggle-{{sphere.id}}", action = "cosmetics-sphere-toggle:{{sphere.id}}") {
                position = absolute; right = 5px; y = 5px; width = 28px; height = 14px; padding = 0px; textAlign = center
                fontSize = 5.4px; fontFamily = geist-mono; borderRadius = "{{= vars.r_sm}}"; borderWidth = .5px
                borderColor = "{{= sphere.enabled ? vars.d_accent : vars.d_border}}"
                background = "{{= sphere.enabled ? alphaColor(vars.d_accent,.18) : vars.d_well}}"
                color = "{{= sphere.enabled ? vars.d_text : vars.d_muted}}"
              }
            }
          }
          panel (id = "cosmetics-sphere-options", style = "nc-card") { padding = "8px 9px"; gap = 6px
            slider "{{i18n.cosmetics.sphere_scale}}" (id = "cosmetics.sphereScale", bind = "cosmetics.sphereScale", min = "0.4", max = "1.8", step = "0.05")
            slider "{{i18n.cosmetics.sphere_glow}}" (id = "cosmetics.sphereGlow", bind = "cosmetics.sphereGlow", min = "0.0", max = "2.0", step = "0.05")
            toggle "{{i18n.cosmetics.sphere_offhand_on_hand}}" (id = "cosmetics.sphereOffhandOnHand", bind = "cosmetics.sphereOffhandOnHand", visual = "compact")
            toggle "{{i18n.cosmetics.sphere_hand_for_vanilla}}" (if = "cosmetics.sphereOffhandOnHand", id = "cosmetics.sphereHandForVanilla", bind = "cosmetics.sphereHandForVanilla", visual = "compact")
            toggle "{{i18n.cosmetics.sphere_float_anim}}" (id = "cosmetics.sphereFloatAnim", bind = "cosmetics.sphereFloatAnim", visual = "compact")
            toggle "{{i18n.cosmetics.sphere_first_person}}" (id = "cosmetics.sphereFirstPerson", bind = "cosmetics.sphereFirstPerson", visual = "compact")
            toggle "{{i18n.cosmetics.sphere_third_person}}" (id = "cosmetics.sphereThirdPerson", bind = "cosmetics.sphereThirdPerson", visual = "compact")
            toggle "{{i18n.cosmetics.sphere_inventory}}" (id = "cosmetics.sphereInventory", bind = "cosmetics.sphereInventory", visual = "compact")
          }
          panel (id = "cosmetics-custom-sphere-card", style = "nc-card") { padding = "8px 9px"; gap = 5px
            row { width = 100%; height = 15px; layout = row; align = center; gap = 4px
              text "{{i18n.cosmetics.custom_sphere_title}}" { grow = 1; height = 11px; fontSize = 6.7px; fontFamily = studio-sans-medium }
              button "{{i18n.cosmetics.custom_sphere_reset}}" (if = "cosmeticsSelectedSphereCustom", id = "cosmetics-sphere-reset-btn", style = "nc-btn", action = "cosmetics-sphere-reset-model") { grow = 0; width = 48px; height = 17px; padding = "0px 6px"; fontSize = 5.9px; borderRadius = "{{= vars.r_sm}}" }
              button "{{i18n.cosmetics.browse_model}}" (id = "cosmetics-sphere-browse-btn", style = "nc-btn nc-btn-primary", action = "cosmetics-sphere-browse") { grow = 0; width = 72px; height = 17px; padding = "0px 7px"; fontSize = 6px; borderRadius = "{{= vars.r_sm}}" }
            }
            text "{{cosmeticsSelectedSphereName}}" { height = 10px; fontSize = 6.6px; fontFamily = studio-sans-medium; color = "{{= vars.d_accent}}" }
            text "{{i18n.cosmetics.custom_sphere_hint}}" (style = "nc-caption")
            row { width = 100%; height = 22px; layout = row; gap = 4px
              input (id = "cosmetics-sphere-path-input", bind = "ui.cosmeticsSpherePathDraft", placeholder = "{{i18n.cosmetics.model_path_placeholder}}", maxlength = "512") { grow = 1; height = 22px; fontSize = 6.5px }
              button "{{i18n.ui.apply}}" (id = "cosmetics-sphere-path-btn", style = "nc-btn", action = "cosmetics-sphere-path") { grow = 0; width = 54px; height = 22px; padding = "0px 8px"; fontSize = 6.5px }
            }
          }
        }
      }
    }

    column (id = "waypoints-page", if = "page=waypoints", style = "nc-scroll") {
      column (if = "{{= ui.waypointManager!='create' && ui.waypointManager!='edit'}}") { width = 100%; gap = 7px
        panel (style = "nc-card") {
          toggle "{{i18n.module.waypoints.label}}" (bind = "waypoints.enabled")
          row (if = "waypointInWorld", style = "nc-wp-world-bar") {
            icon (src = "world") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
            text "{{currentWorldLabel}}" { grow = 1; height = 100%; fontSize = 6.8px; color = "{{= vars.d_muted}}" }
            row (style = "nc-wp-scope-tabs") {
              button "{{i18n.waypoint.scope_world}}" (id = "waypoints-scope-world", style = "nc-wp-scope-tab", action = "sequence:ui-set:waypointScope:world;ui-set:waypointDeleteConfirm:false") { background = "{{= ui.waypointScope!='all' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.waypointScope!='all' ? vars.d_text : vars.d_muted}}" }
              button "{{i18n.waypoint.scope_all}}" (id = "waypoints-scope-all", style = "nc-wp-scope-tab", action = "sequence:ui-set:waypointScope:all;ui-set:waypointDeleteConfirm:false") { background = "{{= ui.waypointScope=='all' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.waypointScope=='all' ? vars.d_text : vars.d_muted}}" }
            }
          }
          row (style = "nc-actions") {
            button "{{i18n.ui.waypoint_add_here}}" (id = "waypoints-tab-here", style = "nc-btn", action = "waypoint-here")
            button "{{i18n.waypoint.create}}" (id = "waypoints-tab-create", style = "nc-btn nc-btn-primary", action = "waypoint-create-open")
            button "{{= ui.waypointDeleteConfirm ? i18n.waypoint.delete_all_confirm : i18n.waypoint.delete_all}}" (if = "!markersEmpty", id = "waypoints-tab-delete-all", style = "nc-btn", action = "waypoint-delete-all") { grow = 0; width = 96px; color = "{{= vars.d_danger}}" }
          }
        }
        text "{{i18n.waypoint.empty}}" (if = "markersEmpty", style = "nc-caption") { height = 26px; textAlign = center }
        repeat (source = "savedWaypoints", as = "marker", key = "{{marker.id}}") { gap = 6px
          row (style = "nc-wp-row") {
            rect (style = "nc-wp-swatch") { fill = "{{= marker.color}}" }
            column (style = "nc-wp-copy") {
              text "{{marker.name}}" (style = "nc-wp-name")
              text "{{marker.meta}}" (style = "nc-wp-meta")
            }
            button (if = "marker.otherWorld", id = "waypoint-tab-bind-{{marker.id}}", style = "nc-wp-icon", action = "waypoint-bind-world:{{marker.id}}", tooltip = "{{i18n.waypoint.bind_current_world}}") { icon (src = "link") { width = 6.5px; height = 6.5px; color = "{{= vars.d_accent}}" } }
            button (style = "nc-wp-icon", action = "waypoint-visibility:{{marker.id}}", tooltip = "{{i18n.ui.visibility}}") { icon (src = "{{= marker.visible ? 'eye' : 'minus'}}") { width = 6.5px; height = 6.5px; color = "{{= marker.visible ? vars.d_text : vars.d_muted}}" } }
            button (id = "waypoint-tab-edit-{{marker.id}}", style = "nc-wp-icon", action = "waypoint-edit:{{marker.id}}", tooltip = "{{i18n.ui.rename}}") { icon (src = "edit") { width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" } }
            button (style = "nc-wp-icon", action = "waypoint-remove:{{marker.id}}", tooltip = "{{i18n.ui.delete}}") { icon (src = "trash") { width = 6.5px; height = 6.5px; color = "{{= vars.d_danger}}" } }
          }
        }
      }
      panel (id = "waypoints-tab-form", if = "{{= ui.waypointManager=='create' || ui.waypointManager=='edit'}}", style = "nc-card") { padding = 12px; gap = 9px
        row (style = "nc-modal-head") {
          icon (src = "anchor") { width = 9px; height = 9px; color = "{{= vars.d_accent}}" }
          text "{{= ui.waypointManager=='edit' ? i18n.waypoint.edit : i18n.waypoint.create}}" (style = "nc-modal-title")
        }
        column (style = "nc-wp-field") {
          text "{{i18n.waypoint.name_optional}}" (style = "nc-wp-label")
          input (id = "waypoints-tab-draft-name", bind = "ui.waypointDraftName", maxlength = "32", placeholder = "{{i18n.ui.waypoint_name_hint}}") { height = 22px }
        }
        row { height = 34px; width = 100%; gap = 4px
          column (style = "nc-wp-field") { grow = 1; text "X" (style = "nc-wp-label"); input (id = "waypoints-tab-draft-x", bind = "ui.waypointDraftX", maxlength = "20") { height = 22px; fontFamily = geist-mono } }
          column (style = "nc-wp-field") { grow = 1; text "Y" (style = "nc-wp-label"); input (id = "waypoints-tab-draft-y", bind = "ui.waypointDraftY", maxlength = "20") { height = 22px; fontFamily = geist-mono } }
          column (style = "nc-wp-field") { grow = 1; text "Z" (style = "nc-wp-label"); input (id = "waypoints-tab-draft-z", bind = "ui.waypointDraftZ", maxlength = "20") { height = 22px; fontFamily = geist-mono } }
        }
        column (style = "nc-wp-field", if = "ui.waypointManager=='edit'") {
          text "{{i18n.waypoint.dimension}}" (style = "nc-wp-label")
          text "{{ui.waypointDraftDimension}}" (style = "nc-caption") { height = 12px; fontSize = 7px }
        }
        row (style = "nc-wp-color-row") {
          text "{{i18n.waypoint.color}}" (style = "nc-wp-label") { grow = 1; height = 100% }
          rect (style = "nc-wp-color") { fill = "{{= ui.waypointDraftColor}}"; stroke = "{{= vars.d_border_hi}}"; strokeWidth = .55px }
          button "{{i18n.waypoint.random_color}}" (id = "waypoints-tab-shuffle", style = "nc-btn", action = "waypoint-shuffle-color") { grow = 0; width = 96px; height = 22px }
        }
        row (style = "nc-wp-footer") {
          button "{{i18n.ui.cancel}}" (id = "waypoints-tab-cancel", style = "nc-btn", action = "waypoint-cancel")
          button "{{i18n.ui.apply}}" (id = "waypoints-tab-apply", style = "nc-btn nc-btn-primary", action = "waypoint-apply")
        }
      }
    }

    column (id = "events-page", if = "page=events", style = "nc-scroll") {
      panel (style = "nc-card") { gap = 6px
        row { width = 100%; height = 22px; layout = row; align = center; gap = 6px
          icon (src = "events") { width = 10px; height = 10px; color = "{{= vars.d_accent}}" }
          text "{{hwEventsSummary}}" { grow = 1; height = 100%; fontSize = 7.2px; fontFamily = studio-sans-medium }
          button "{{i18n.hwEvents.hud_toggle}}" (id = "hw-events-hud-pill", style = "nc-pill", action = "toggle:hwhelper.events.showHud") { grow = 0; width = 46px; height = 20px; fontSize = 6.3px; borderColor = "{{= hwhelper.events.showHud ? vars.d_accent : vars.d_border}}"; background = "{{= hwhelper.events.showHud ? alphaColor(vars.d_accent,.14) : vars.d_pill_bg}}"; color = "{{= hwhelper.events.showHud ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.hwEvents.refresh}}" (id = "hw-events-refresh-btn", style = "nc-btn nc-btn-primary", action = "hw-events-refresh") { grow = 0; width = 66px; height = 20px; fontSize = 6.5px }
        }
        row { width = 100%; height = 21px; layout = row; gap = 2px; padding = 1.5px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
          button "{{i18n.hwEvents.mode.all}}" (style = "nc-filter", action = "set:hwhelper.events.modeFilter:all") { background = "{{= hwhelper.events.modeFilter=='all' ? vars.d_hover : '#00000000'}}"; color = "{{= hwhelper.events.modeFilter=='all' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.hwEvents.mode.solo}}" (style = "nc-filter", action = "set:hwhelper.events.modeFilter:solo") { background = "{{= hwhelper.events.modeFilter=='solo' ? vars.d_hover : '#00000000'}}"; color = "{{= hwhelper.events.modeFilter=='solo' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.hwEvents.mode.duo}}" (style = "nc-filter", action = "set:hwhelper.events.modeFilter:duo") { background = "{{= hwhelper.events.modeFilter=='duo' ? vars.d_hover : '#00000000'}}"; color = "{{= hwhelper.events.modeFilter=='duo' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.hwEvents.mode.trio}}" (style = "nc-filter", action = "set:hwhelper.events.modeFilter:trio") { background = "{{= hwhelper.events.modeFilter=='trio' ? vars.d_hover : '#00000000'}}"; color = "{{= hwhelper.events.modeFilter=='trio' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.hwEvents.mode.clan}}" (style = "nc-filter", action = "set:hwhelper.events.modeFilter:clan") { background = "{{= hwhelper.events.modeFilter=='clan' ? vars.d_hover : '#00000000'}}"; color = "{{= hwhelper.events.modeFilter=='clan' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.hwEvents.mode.lite121}}" (style = "nc-filter", action = "set:hwhelper.events.modeFilter:lite121") { background = "{{= hwhelper.events.modeFilter=='lite121' ? vars.d_hover : '#00000000'}}"; color = "{{= hwhelper.events.modeFilter=='lite121' ? vars.d_text : vars.d_muted}}" }
        }
        row { width = 100%; height = 20px; layout = row; gap = 4px
          button "{{i18n.hwEvents.rarity.all}}" (style = "nc-pill", action = "set:hwhelper.events.rarityFilter:all") { height = 19px; fontSize = 6.2px; borderColor = "{{= hwhelper.events.rarityFilter=='all' ? vars.d_accent : vars.d_border}}" }
          button "{{i18n.hwEvents.rarity.legendary}}" (style = "nc-pill", action = "set:hwhelper.events.rarityFilter:legendary") { height = 19px; fontSize = 6.2px; borderColor = "{{= hwhelper.events.rarityFilter=='legendary' ? vars.d_warn : vars.d_border}}"; color = "{{= hwhelper.events.rarityFilter=='legendary' ? vars.d_warn : vars.d_muted}}" }
          button "{{i18n.hwEvents.rarity.mythic}}" (style = "nc-pill", action = "set:hwhelper.events.rarityFilter:mythic") { height = 19px; fontSize = 6.2px; borderColor = "{{= hwhelper.events.rarityFilter=='mythic' ? (vars.is_light ? '#A21CAF' : '#E879F9') : vars.d_border}}"; color = "{{= hwhelper.events.rarityFilter=='mythic' ? (vars.is_light ? '#A21CAF' : '#E879F9') : vars.d_muted}}" }
          button "{{i18n.hwEvents.rarity.rare}}" (style = "nc-pill", action = "set:hwhelper.events.rarityFilter:rare") { height = 19px; fontSize = 6.2px; borderColor = "{{= hwhelper.events.rarityFilter=='rare' ? (vars.is_light ? '#0284C7' : '#38BDF8') : vars.d_border}}"; color = "{{= hwhelper.events.rarityFilter=='rare' ? (vars.is_light ? '#0284C7' : '#38BDF8') : vars.d_muted}}" }
        }
      }
      text "{{= hwEventsLoading ? i18n.hwEvents.loading : i18n.hwEvents.empty}}" (if = "hwEventsEmpty", style = "nc-caption") { height = 28px; textAlign = center }
      repeat (source = "hwEvents", as = "ev", key = "{{ev.id}}") { gap = 6px
        row (style = "nc-wp-row") { height = 42px
          rect (style = "nc-wp-swatch") { height = 24px; fill = "{{= ev.rarityColor}}" }
          column (style = "nc-wp-copy") { gap = 4px
            row { width = 100%; height = 11px; layout = row; align = center; gap = 5px
              text "{{ev.title}}" { height = 11px; fontSize = 7.6px; fontFamily = studio-sans-medium }
              text "{{ev.rarityBadge}}" { height = 11px; fontSize = 6px; fontFamily = studio-sans-medium; color = "{{= ev.rarityColor}}" }
            }
            text "{{ev.meta}}" (style = "nc-wp-meta") { height = 8px; fontSize = 6px }
          }
          button "{{= ev.canJoin ? i18n.hwEvents.join : '1.21'}}" (id = "hw-join-{{ev.id}}", style = "nc-btn", action = "hw-event-join:{{ev.id}}") { grow = 0; width = 62px; height = 22px; fontSize = 6.6px; borderWidth = "{{= ev.canJoin ? 0 : .55}}"; background = "{{= ev.canJoin ? vars.d_accent : vars.d_pill_bg}}"; color = "{{= ev.canJoin ? vars.d_on_accent : vars.d_muted}}" }
        }
      }
    }

    panel (id = "music-page", if = "{{= page=='music'}}") {
      position = absolute; x = 0px; y = "{{= vars.m_hdr_h}}"; width = 100%; height = "{{= max(0,boxHeight-vars.m_hdr_h)}}"
      layout = absolute; padding = 0px; background = #00000000; borderWidth = 0px; exitDuration = 0ms
    }

    column (id = "settings-list", if = "{{= page=='settings' && ui.settingsSection=='appearance'}}", style = "nc-scroll") { padding = "6px 13px 10px 13px"; gap = 5.5px
      panel (style = "nc-card") { padding = "6px 9px"; gap = 4.5px
        row (style = "nc-card-head") { height = 19px
          icon (src = "palette") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
          text "{{i18n.ui.theme}}" (style = "nc-card-title")
          panel { width = 128px; height = 19px; layout = row; padding = 1.5px; gap = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = "{{= theme.borderWidth*.92}}"; borderColor = "{{= vars.d_well_border}}"
            button "{{i18n.ui.theme_style_new}}" (id = "theme-skin-default", action = "theme-skin:default", style = "nc-seg-tab") {
              borderWidth = "{{= (!skin.enabled && skin.preset!='classic') ? theme.borderWidth*.84 : 0}}"; borderColor = "{{= vars.t_on_border}}"
              background = "{{= (!skin.enabled && skin.preset!='classic') ? vars.t_on_solid : '#00000000'}}"
              color = "{{= (!skin.enabled && skin.preset!='classic') ? vars.d_text : vars.d_muted}}"
            }
            button "{{i18n.ui.theme_style_classic}}" (id = "theme-skin-classic", action = "theme-skin:classic", style = "nc-seg-tab") {
              borderWidth = "{{= (!skin.enabled && skin.preset=='classic') ? theme.borderWidth*.84 : 0}}"; borderColor = "{{= vars.t_on_border}}"
              background = "{{= (!skin.enabled && skin.preset=='classic') ? vars.t_on_solid : '#00000000'}}"
              color = "{{= (!skin.enabled && skin.preset=='classic') ? vars.d_text : vars.d_muted}}"
            }
          }
        }
        row { width = 100%; height = 42px; gap = 6px
          button (id = "option.theme-mode.dark", action = "theme-base:dark", style = "nc-theme-card", tooltip = "{{i18n.theme.dark}}") {
            let isDarkCard = "!vars.is_light && !vars.is_user_custom"
            height = 42px
            background = "{{= vars.isDarkCard ? vars.t_on_solid : vars.t_off}}"
            borderWidth = "{{= vars.isDarkCard ? .75 : .55}}"
            borderColor = "{{= vars.isDarkCard ? vars.t_ring : vars.t_off_border}}"
            rect { position = absolute; x = 4.5px; y = 3.5px; width = "{{= max(0,boxWidth-9)}}"; height = 21px; radius = "{{= vars.r_sm}}"; fill = #0A0C11; stroke = #FFFFFF20; strokeWidth = .5px }
            rect { position = absolute; x = 7px; y = 5.5px; width = "{{= max(0,boxWidth-14)}}"; height = 3px; radius = 1.5px; fill = #FFFFFF1C }
            rect { position = absolute; x = 7px; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF26 }
            rect { position = absolute; x = "{{= 10 + max(0,(boxWidth-20)/3)}}"; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF12 }
            rect { position = absolute; x = "{{= 13 + max(0,(boxWidth-20)*2/3)}}"; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF1C }
            rect { position = absolute; x = 7px; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF12 }
            rect { position = absolute; x = "{{= 10 + max(0,(boxWidth-20)/3)}}"; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF22 }
            rect { position = absolute; x = "{{= 13 + max(0,(boxWidth-20)*2/3)}}"; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF12 }
            text "{{i18n.theme.dark}}" {
              position = absolute; x = 6.5px; bottom = 3px; width = "{{= max(0,boxWidth-22)}}"; height = 10.5px
              fontFamily = studio-sans-medium; fontSize = 6.8px
              color = "{{= vars.isDarkCard ? vars.d_text : vars.d_muted}}"
            }
            circle (if = "{{= vars.isDarkCard}}") { position = absolute; right = 5.5px; bottom = 4px; width = 8.5px; height = 8.5px; fill = "{{= vars.d_accent}}" }
            icon (src = "check", if = "{{= vars.isDarkCard}}") { position = absolute; right = 7px; bottom = 5.5px; width = 5.5px; height = 5.5px; strokeWidth = 2.1px; color = "{{= vars.d_on_accent}}" }
          }
          button (id = "option.theme-mode.light", action = "theme-base:light", style = "nc-theme-card", tooltip = "{{i18n.theme.light}}") {
            let isLightCard = "vars.is_light && !vars.is_user_custom"
            height = 42px
            background = "{{= vars.isLightCard ? vars.t_on_solid : vars.t_off}}"
            borderWidth = "{{= vars.isLightCard ? .75 : .55}}"
            borderColor = "{{= vars.isLightCard ? vars.t_ring : vars.t_off_border}}"
            rect { position = absolute; x = 4.5px; y = 3.5px; width = "{{= max(0,boxWidth-9)}}"; height = 21px; radius = "{{= vars.r_sm}}"; fill = #E7ECF4; stroke = #0F172A24; strokeWidth = .5px }
            rect { position = absolute; x = 7px; y = 5.5px; width = "{{= max(0,boxWidth-14)}}"; height = 3px; radius = 1.5px; fill = #FFFFFF }
            rect { position = absolute; x = 7px; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF; stroke = #0F172A1C; strokeWidth = .4px }
            rect { position = absolute; x = "{{= 10 + max(0,(boxWidth-20)/3)}}"; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #D8E0EC }
            rect { position = absolute; x = "{{= 13 + max(0,(boxWidth-20)*2/3)}}"; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF; stroke = #0F172A1C; strokeWidth = .4px }
            rect { position = absolute; x = 7px; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #D8E0EC }
            rect { position = absolute; x = "{{= 10 + max(0,(boxWidth-20)/3)}}"; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #FFFFFF; stroke = #0F172A1C; strokeWidth = .4px }
            rect { position = absolute; x = "{{= 13 + max(0,(boxWidth-20)*2/3)}}"; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = #D8E0EC }
            text "{{i18n.theme.light}}" {
              position = absolute; x = 6.5px; bottom = 3px; width = "{{= max(0,boxWidth-22)}}"; height = 10.5px
              fontFamily = studio-sans-medium; fontSize = 6.8px
              color = "{{= vars.isLightCard ? vars.d_text : vars.d_muted}}"
            }
            circle (if = "{{= vars.isLightCard}}") { position = absolute; right = 5.5px; bottom = 4px; width = 8.5px; height = 8.5px; fill = "{{= vars.d_accent}}" }
            icon (src = "check", if = "{{= vars.isLightCard}}") { position = absolute; right = 7px; bottom = 5.5px; width = 5.5px; height = 5.5px; strokeWidth = 2.1px; color = "{{= vars.d_on_accent}}" }
          }
          button (id = "option.theme-mode.custom", action = "theme-base:custom", style = "nc-theme-card", tooltip = "{{i18n.theme.custom}}") {
            let isCustomCard = "vars.is_user_custom"
            height = 42px
            background = "{{= vars.isCustomCard ? vars.t_on_solid : vars.t_off}}"
            borderWidth = "{{= vars.isCustomCard ? .75 : .55}}"
            borderColor = "{{= vars.isCustomCard ? vars.t_ring : vars.t_off_border}}"
            rect { position = absolute; x = 4.5px; y = 3.5px; width = "{{= max(0,boxWidth-9)}}"; height = 21px; radius = "{{= vars.r_sm}}"; fill = "{{= theme.customBackground}}"; stroke = "{{= alphaColor(theme.customText,.22)}}"; strokeWidth = .5px }
            rect { position = absolute; x = 7px; y = 5.5px; width = "{{= max(0,boxWidth-14)}}"; height = 3px; radius = 1.5px; fill = "{{= theme.customSurface}}" }
            rect { position = absolute; x = 7px; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = "{{= theme.customAccent}}" }
            rect { position = absolute; x = "{{= 10 + max(0,(boxWidth-20)/3)}}"; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = "{{= theme.customRaised}}" }
            rect { position = absolute; x = "{{= 13 + max(0,(boxWidth-20)*2/3)}}"; y = 10px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = "{{= theme.customSurface}}" }
            rect { position = absolute; x = 7px; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = "{{= theme.customRaised}}" }
            rect { position = absolute; x = "{{= 10 + max(0,(boxWidth-20)/3)}}"; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = "{{= theme.customAccent}}" }
            rect { position = absolute; x = "{{= 13 + max(0,(boxWidth-20)*2/3)}}"; y = 16.5px; width = "{{= max(0,(boxWidth-20)/3)}}"; height = 5.2px; radius = 1.4px; fill = "{{= theme.customRaised}}" }
            text "{{i18n.theme.custom}}" {
              position = absolute; x = 6.5px; bottom = 3px; width = "{{= max(0,boxWidth-22)}}"; height = 10.5px
              fontFamily = studio-sans-medium; fontSize = 6.8px
              color = "{{= vars.isCustomCard ? vars.d_text : vars.d_muted}}"
            }
            circle (if = "{{= vars.isCustomCard}}") { position = absolute; right = 5.5px; bottom = 4px; width = 8.5px; height = 8.5px; fill = "{{= vars.d_accent}}" }
            icon (src = "check", if = "{{= vars.isCustomCard}}") { position = absolute; right = 7px; bottom = 5.5px; width = 5.5px; height = 5.5px; strokeWidth = 2.1px; color = "{{= vars.d_on_accent}}" }
          }
        }
        row { width = 100%; height = 21px; gap = 4px; align = center
          button (id = "palette-classic", action = "theme-palette:classic", style = "nc-palette-chip", tooltip = "{{i18n.ui.palette_classic}}") {
            height = 21px
            borderColor = "{{= themeAccentPreset=='classic' ? vars.t_ring : vars.t_off_border}}"
            background = "{{= themeAccentPreset=='classic' ? vars.t_on_solid : vars.t_off}}"
            circle { width = 7px; height = 7px; fill = "{{= vars.is_light ? '#111318' : '#E4E7F0'}}" }
            text "{{i18n.ui.palette_classic}}" (if = "{{= vars.m_w>=460}}") { fontSize = 6.2px; fontFamily = studio-sans-medium; color = "{{= themeAccentPreset=='classic' ? vars.d_text : vars.d_muted}}" }
          }
          button (id = "palette-blue", action = "theme-palette:blue", style = "nc-palette-chip", tooltip = "{{i18n.ui.palette_blue}}") {
            height = 21px
            borderColor = "{{= themeAccentPreset=='blue' ? '#3B82F688' : vars.t_off_border}}"
            background = "{{= themeAccentPreset=='blue' ? '#3B82F622' : vars.t_off}}"
            circle { width = 7px; height = 7px; fill = #3B82F6 }
            text "{{i18n.ui.palette_blue}}" (if = "{{= vars.m_w>=460}}") { fontSize = 6.2px; fontFamily = studio-sans-medium; color = "{{= themeAccentPreset=='blue' ? vars.d_text : vars.d_muted}}" }
          }
          button (id = "palette-violet", action = "theme-palette:violet", style = "nc-palette-chip", tooltip = "{{i18n.ui.palette_violet}}") {
            height = 21px
            borderColor = "{{= themeAccentPreset=='violet' ? '#8B5CF688' : vars.t_off_border}}"
            background = "{{= themeAccentPreset=='violet' ? '#8B5CF622' : vars.t_off}}"
            circle { width = 7px; height = 7px; fill = #8B5CF6 }
            text "{{i18n.ui.palette_violet}}" (if = "{{= vars.m_w>=460}}") { fontSize = 6.2px; fontFamily = studio-sans-medium; color = "{{= themeAccentPreset=='violet' ? vars.d_text : vars.d_muted}}" }
          }
          button (id = "palette-green", action = "theme-palette:green", style = "nc-palette-chip", tooltip = "{{i18n.ui.palette_green}}") {
            height = 21px
            borderColor = "{{= themeAccentPreset=='green' ? '#10B98188' : vars.t_off_border}}"
            background = "{{= themeAccentPreset=='green' ? '#10B98122' : vars.t_off}}"
            circle { width = 7px; height = 7px; fill = #10B981 }
            text "{{i18n.ui.palette_green}}" (if = "{{= vars.m_w>=460}}") { fontSize = 6.2px; fontFamily = studio-sans-medium; color = "{{= themeAccentPreset=='green' ? vars.d_text : vars.d_muted}}" }
          }
          button (id = "palette-red", action = "theme-palette:red", style = "nc-palette-chip", tooltip = "{{i18n.ui.palette_red}}") {
            height = 21px
            borderColor = "{{= themeAccentPreset=='red' ? '#EF444488' : vars.t_off_border}}"
            background = "{{= themeAccentPreset=='red' ? '#EF444422' : vars.t_off}}"
            circle { width = 7px; height = 7px; fill = #EF4444 }
            text "{{i18n.ui.palette_red}}" (if = "{{= vars.m_w>=460}}") { fontSize = 6.2px; fontFamily = studio-sans-medium; color = "{{= themeAccentPreset=='red' ? vars.d_text : vars.d_muted}}" }
          }
          button (id = "palette-amber", action = "theme-palette:amber", style = "nc-palette-chip", tooltip = "{{i18n.ui.palette_amber}}") {
            height = 21px
            borderColor = "{{= themeAccentPreset=='amber' ? '#D9770688' : vars.t_off_border}}"
            background = "{{= themeAccentPreset=='amber' ? '#D9770622' : vars.t_off}}"
            circle { width = 7px; height = 7px; fill = #D97706 }
            text "{{i18n.ui.palette_amber}}" (if = "{{= vars.m_w>=460}}") { fontSize = 6.2px; fontFamily = studio-sans-medium; color = "{{= themeAccentPreset=='amber' ? vars.d_text : vars.d_muted}}" }
          }
        }
        column (if = "{{= vars.is_user_custom}}") { width = 100%; gap = 5px; padding = "2px 0px 0px 0px"
          rect (style = "nc-divider")
          text "{{i18n.ui.appearance_colors}}" (style = "nc-section") { height = 12px }
          panel { width = 100%; layout = grid; columns = 2; minCellWidth = 148px; gap = 5px; padding = 0px
            color "{{i18n.field.customBackground}}" (id = "custom-background", bind = "theme.customBackground") { width = 100%; height = 24px }
            color "{{i18n.field.customSurface}}" (id = "custom-surface", bind = "theme.customSurface") { width = 100%; height = 24px }
            color "{{i18n.field.customRaised}}" (id = "custom-raised", bind = "theme.customRaised") { width = 100%; height = 24px }
            color "{{i18n.field.customText}}" (id = "custom-text", bind = "theme.customText") { width = 100%; height = 24px }
            color "{{i18n.field.accent}}" (id = "custom-accent", bind = "theme.customAccent") { width = 100%; height = 24px }
          }
        }
      }

      panel { width = 100%; layout = masonry; columns = 2; minCellWidth = 185px; gap = 7px; padding = 0px
        panel (style = "nc-card") { padding = "7px 10px"; gap = 4.5px
          row (style = "nc-card-head") { height = 14px
            icon (src = "blur") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
            text "{{i18n.ui.appearance_glass}}" (style = "nc-card-title")
          }
          slider "{{i18n.ui.transparency}}" (id = "style-transparency", bind = "theme.backgroundOpacity", min = "0", max = "80", step = "1", value-scale = "-100", value-offset = "100", unit = "%")
          toggle "{{i18n.field.grain}}" (id = "style-grain", bind = "theme.effects.grain")
          slider "{{i18n.field.grainAmount}}" (id = "style-grain-amount", if = "theme.effects.grain", bind = "theme.effects.grainAmount", min = "0", max = ".15", step = ".005")
          slider "{{i18n.field.grainScale}}" (id = "style-grain-scale", if = "theme.effects.grain", bind = "theme.effects.grainScale", min = ".5", max = "4", step = ".1", unit = "x")
          toggle "{{i18n.field.backgroundBlur}}" (id = "glass-blur", bind = "theme.effects.backgroundBlur")
          slider "{{i18n.field.blurRadius}}" (id = "glass-radius", if = "theme.effects.backgroundBlur", bind = "theme.blurRadius", min = "0", max = "32", step = "1", unit = " px")
          slider "{{i18n.field.blurQuality}}" (id = "glass-quality", if = "theme.effects.backgroundBlur", bind = "theme.blurQuality", min = "1", max = "6", step = "1")
        }
        panel (style = "nc-card") { padding = "7px 10px"; gap = 4.5px
          row (style = "nc-card-head") { height = 14px
            icon (src = "motion") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
            text "{{i18n.ui.appearance_motion}}" (style = "nc-card-title")
          }
          slider "{{i18n.field.radius}}" (id = "style-radius", bind = "theme.radius", min = "0", max = "16", step = "1", unit = " px")
          slider "{{i18n.field.borderWidth}}" (id = "style-border-width", bind = "theme.borderWidth", min = "0", max = "2", step = ".1", unit = " px")
          column { width = 100%; gap = 3px
            text "{{i18n.field.numericMotion}}" { height = 10px; fontSize = 6.9px; color = "{{= vars.d_muted}}" }
            choice "" (id = "style-numeric-motion", bind = "theme.motion.numericMotion", options = "off|roll|fade|slide", option-labels = "{{i18n.numericMotion.off}}|{{i18n.numericMotion.roll}}|{{i18n.numericMotion.fade}}|{{i18n.numericMotion.slide}}", visual = "segmented") { height = 21px }
          }
          slider "{{i18n.field.animationSpeed}}" (id = "appearance-anim-speed", bind = "menu.animationSpeed", min = ".25", max = "3", step = ".05", unit = "x")
          column { width = 100%; gap = 3px
            text "{{i18n.field.fontWeight}}" { height = 10px; fontSize = 6.9px; color = "{{= vars.d_muted}}" }
            choice "" (id = "style-font-weight", bind = "theme.fontWeight", options = "regular|bold", option-labels = "{{i18n.option.regular}}|{{i18n.option.bold}}", visual = "segmented") { height = 21px }
          }
          slider "{{i18n.field.fontTracking}}" (id = "style-font-tracking", bind = "theme.fontTracking", min = "-.6", max = "2", step = ".05")
        }
        panel (id = "appearance-holiday-card", if = "holidayDecorAllowed", style = "nc-card") { padding = "8px 10px"; gap = 6px
          row (style = "nc-card-head") { height = 14px
            icon (src = "enchant-glint") { width = 9px; height = 9px; color = "{{= holidayDecor.enabled ? vars.d_accent : vars.d_muted}}" }
            text "{{i18n.module.holidayDecor.label}}" (style = "nc-card-title")
            text "{{= holidayDecor.enabled ? i18n.holiday.status.on : i18n.holiday.status.off}}" (style = "nc-badge") {
              background = "{{= holidayDecor.enabled ? vars.t_on_solid : vars.t_off}}"
              borderWidth = .5px; borderColor = "{{= holidayDecor.enabled ? vars.t_on_border : vars.d_well_border}}"
              color = "{{= holidayDecor.enabled ? vars.d_text : vars.d_muted}}"
            }
          }
          toggle "{{i18n.field.holidayDecor.enabled}}" (id = "appearance-holiday-enabled", bind = "holidayDecor.enabled", visual = "compact")
          column (if = "holidayDecor.enabled") { width = 100%; gap = 6px; padding = 0px
            column { width = 100%; gap = 3px
              text "{{i18n.field.holidayDecor.scope}}" { height = 10px; fontSize = 6.9px; color = "{{= vars.d_muted}}" }
              choice "" (id = "appearance-holiday-scope", bind = "holidayDecor.scope", options = "clickgui|hud|both", option-labels = "{{i18n.choice.holidayDecor.scope.clickgui}}|{{i18n.choice.holidayDecor.scope.hud}}|{{i18n.choice.holidayDecor.scope.both}}", visual = "segmented") { height = 21px }
            }
            column { width = 100%; gap = 3px
              text "{{i18n.field.holidayDecor.mode}}" { height = 10px; fontSize = 6.9px; color = "{{= vars.d_muted}}" }
              choice "" (id = "appearance-holiday-mode", bind = "holidayDecor.mode", options = "auto|always", option-labels = "{{i18n.choice.holidayDecor.mode.auto}}|{{i18n.choice.holidayDecor.mode.always}}", visual = "segmented") { height = 21px }
            }
            toggle "{{i18n.field.holidayDecor.snowfall}}" (id = "appearance-holiday-snowfall", if = "{{= holidayDecor.scope!='hud'}}", bind = "holidayDecor.snowfall", visual = "compact")
            toggle "{{i18n.field.holidayDecor.garland}}" (id = "appearance-holiday-garland", if = "{{= holidayDecor.scope!='hud'}}", bind = "holidayDecor.garland", visual = "compact")
            toggle "{{i18n.field.holidayDecor.frost}}" (id = "appearance-holiday-frost", bind = "holidayDecor.frost", visual = "compact")
            toggle "{{i18n.field.holidayDecor.snowCaps}}" (id = "appearance-holiday-snowcaps", bind = "holidayDecor.snowCaps", visual = "compact")
          }
        }
      }

      row { width = 100%; height = 24px; gap = 6px; align = center; justify = end
        button (id = "style-reset", action = "theme-reset", style = "nc-btn") {
          grow = 0; width = 148px; height = 24px
          icon (src = "reset") { width = 8.5px; height = 8.5px; color = "{{= vars.d_muted}}" }
          text "{{i18n.ui.reset_appearance}}" { fontSize = 6.8px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
        }
      }
    }

    column (id = "interface-list", if = "{{= page=='settings' && ui.settingsSection=='interface'}}", style = "nc-scroll") { gap = 8px
      panel (style = "nc-card") { gap = 7px
        row (style = "nc-setting-row") {
          panel (style = "nc-setting-icon") { icon (src = "language") { width = 10px; height = 10px; color = "{{= vars.d_muted}}" } }
          column { grow = 1; height = 100%; justify = center; gap = 1.5px; overflow = hidden
            text "{{i18n.common.language}}" { height = 10px; fontSize = 7.4px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
            text "{{i18n.ui.language_desc}}" (style = "nc-caption")
          }
          choice "" (id = "language", bind = "language", options = "en|ru", option-labels = "English|Русский", visual = "segmented") {
            width = "{{= boxWidth<240 ? 96 : 124}}"; height = 22px
          }
        }
        rect (style = "nc-divider")
        button (id = "binding-menu", action = "bind-key:menu", style = "nc-binding") {
          height = 34px; padding = "0px 8px"; background = "{{= vars.t_off}}"; borderColor = "{{= vars.d_well_border}}"
          panel (style = "nc-setting-icon") { background = "{{= vars.d_well}}"; icon (src = "studio-bind") { width = 10px; height = 10px; color = "{{= bindingCapture=='menu' ? vars.d_accent : vars.d_muted}}" } }
          column { grow = 1; height = 100%; justify = center; gap = 1.5px; overflow = hidden
            text "{{i18n.binding.menu}}" { height = 10px; fontSize = 7.4px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
            text "{{i18n.ui.menu_key_desc}}" (style = "nc-caption")
          }
          text "{{menuBindingLabel}}" (style = "nc-menu-key") {
            borderColor = "{{= bindingCapture=='menu' ? vars.d_accent : alphaColor(vars.d_text,.18)}}"
          }
        }
        text "{{i18n.ui.escape_cancels_delete_unbinds}}" (if = "bindingCapture", style = "nc-caption")
        button (id = "interface-open-keybinds", action = "ui-set:settingsSection:keybinds", style = "nc-bind-row") {
          height = 26px; padding = "0px 8px"; background = "{{= vars.t_off}}"; borderColor = "{{= vars.d_well_border}}"
          icon (src = "keystrokes") { width = 9.5px; height = 9.5px; color = "{{= vars.d_muted}}" }
          text "{{i18n.ui.open_all_keybinds}}" { grow = 1; height = 100%; fontSize = 7px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
          text "{{keybindsTotalBound}}" (style = "nc-badge") { background = "{{= vars.d_well}}"; color = "{{= vars.d_muted}}" }
          icon (src = "arrow-right") { width = 8px; height = 8px; color = "{{= vars.d_muted}}" }
        }
      }

      panel (style = "nc-card") { gap = 8px
        row (style = "nc-card-head") {
          icon (src = "studio-scale") { width = 9.5px; height = 9.5px; color = "{{= vars.d_muted}}" }
          text "{{i18n.ui.interface_scale_group}}" (style = "nc-card-title")
          button "{{i18n.ui.reset}}" (id = "interface-scale-reset", action = "sequence:set:menu.scale:1;set:menu.hudScale:1;set:menu.fontScale:1;set:menu.animationSpeed:1", style = "nc-btn") {
            grow = 0; width = 56px; height = 17px; padding = "0px 6px"; fontSize = 6px; borderRadius = "{{= vars.r_sm}}"
          }
        }
        slider "{{i18n.ui.gui_size}}" (id = "menu.scale", bind = "menu.scale", min = "75", max = "150", step = "1", value-scale = "100", unit = "%")
        row { width = 100%; height = 18px; gap = 4px
          button "85%" (id = "menu-scale-85", action = "set:menu.scale:0.85", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.scale-0.85)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.scale-0.85)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.scale-0.85)<0.015 ? vars.d_text : vars.d_muted}}"
          }
          button "100%" (id = "menu-scale-100", action = "set:menu.scale:1", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.scale-1)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.scale-1)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.scale-1)<0.015 ? vars.d_text : vars.d_muted}}"
          }
          button "115%" (id = "menu-scale-115", action = "set:menu.scale:1.15", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.scale-1.15)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.scale-1.15)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.scale-1.15)<0.015 ? vars.d_text : vars.d_muted}}"
          }
          button "125%" (id = "menu-scale-125", action = "set:menu.scale:1.25", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.scale-1.25)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.scale-1.25)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.scale-1.25)<0.015 ? vars.d_text : vars.d_muted}}"
          }
        }
        slider "{{i18n.ui.hud_size}}" (id = "menu.hudScale", bind = "menu.hudScale", min = "50", max = "200", step = "1", value-scale = "100", unit = "%")
        row { width = 100%; height = 18px; gap = 4px
          button "75%" (id = "hud-scale-75", action = "set:menu.hudScale:0.75", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.hudScale-0.75)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.hudScale-0.75)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.hudScale-0.75)<0.015 ? vars.d_text : vars.d_muted}}"
          }
          button "100%" (id = "hud-scale-100", action = "set:menu.hudScale:1", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.hudScale-1)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.hudScale-1)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.hudScale-1)<0.015 ? vars.d_text : vars.d_muted}}"
          }
          button "125%" (id = "hud-scale-125", action = "set:menu.hudScale:1.25", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.hudScale-1.25)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.hudScale-1.25)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.hudScale-1.25)<0.015 ? vars.d_text : vars.d_muted}}"
          }
          button "150%" (id = "hud-scale-150", action = "set:menu.hudScale:1.5", style = "nc-scale-pill") {
            borderColor = "{{= abs(menu.hudScale-1.5)<0.015 ? vars.d_accent : vars.d_border}}"
            background = "{{= abs(menu.hudScale-1.5)<0.015 ? alphaColor(vars.d_accent,.14) : vars.d_well}}"
            color = "{{= abs(menu.hudScale-1.5)<0.015 ? vars.d_text : vars.d_muted}}"
          }
        }
        rect (style = "nc-divider")
        panel { width = 100%; layout = grid; columns = 2; minCellWidth = 155px; gap = 8px; padding = 0px
          slider "{{i18n.field.fontScale}}" (id = "menu.fontScale", bind = "menu.fontScale", min = "80", max = "130", step = "1", value-scale = "100", unit = "%")
          slider "{{i18n.field.animationSpeed}}" (id = "menu.animationSpeed", bind = "menu.animationSpeed", min = ".25", max = "3", step = ".05", unit = "x")
        }
      }

      panel (style = "nc-card") { gap = 7px
        row (style = "nc-card-head") {
          icon (src = "sliders") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
          text "{{i18n.ui.interface_behavior_group}}" (style = "nc-card-title")
        }
        toggle "{{i18n.field.menu.chatHudEditor}}" (id = "menu.chatHudEditor", bind = "menu.chatHudEditor")
        toggle "{{i18n.field.hideWithGameHud}}" (id = "hud.hideWithGameHud", bind = "hud.hideWithGameHud")
        toggle "{{i18n.field.snap}}" (id = "hud.snap", bind = "hud.snap")
        toggle "{{i18n.field.vanillaBlur}}" (id = "menu.vanillaBlur", if = "vanillaBlurSupported", bind = "menu.vanillaBlur")
      }

      panel (style = "nc-card") { gap = 7px
        button (id = "theme-file-settings", action = "ui-toggle:scriptsOpen", style = "nc-bind-row") {
          height = 28px; padding = "0px 8px"; background = "{{= vars.t_off}}"; borderColor = "{{= vars.d_well_border}}"
          icon (src = "layers") { width = 9.5px; height = 9.5px; color = "{{= vars.d_muted}}" }
          text "{{i18n.ui.interface_scripts}}" { grow = 1; height = 100%; fontSize = 7.2px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
          text "{{= skin.enabled ? skin.file : i18n.ui.builtin_skin}}" (style = "nc-badge") {
            background = "{{= skin.enabled ? alphaColor(vars.d_accent,.14) : vars.d_raised}}"
            color = "{{= skin.enabled ? vars.d_text : vars.d_muted}}"
          }
          icon (src = "{{= ui.scriptsOpen ? 'minus' : 'chevron-down'}}") { width = 8px; height = 8px; color = "{{= vars.d_muted}}" }
        }
        column (if = "ui.scriptsOpen") { width = 100%; gap = 7px; padding = "2px 0px 0px 0px"
          toggle "{{i18n.ui.custom_nc_file}}" (bind = "skin.enabled")
          input (bind = "skin.file", maxlength = "68")
          row (style = "nc-actions") {
            button "{{i18n.ui.reload_nc}}" (style = "nc-btn", action = "reload-skin")
            button "{{i18n.ui.export_nc}}" (style = "nc-btn", action = "create-examples")
          }
          panel { width = 100%; padding = "5px 8px"; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_sm}}"; borderWidth = .5px; borderColor = "{{= vars.d_border}}"
            text "{{skinStatus}}" (style = "nc-caption") { height = 18px; textOverflow = wrap }
          }
        }
      }
    }

    column (id = "keybinds-list", if = "{{= page=='settings' && ui.settingsSection=='keybinds'}}", style = "nc-scroll") { gap = 8px
      row { width = 100%; height = 24px; gap = 6px; align = center
        panel { grow = 1; height = 24px; layout = absolute
          input (id = "keybind-search", bind = "ui.keybindSearch", placeholder = "{{i18n.ui.keybinds_search}}", maxlength = "64") {
            position = absolute; x = 0px; y = 0px; width = 100%; height = 24px
            padding = "0px 22px 0px 24px"; borderRadius = "{{= vars.r_ctrl}}"; fontSize = 7px
          }
          icon (src = "search") { position = absolute; x = 8px; y = 7.5px; width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
          button (id = "keybind-search-clear", if = "{{= len(ui.keybindSearch)>0}}", action = "ui-set:keybindSearch:") {
            position = absolute; right = 4px; y = 4px; width = 16px; height = 16px; padding = 0px; borderRadius = "{{= vars.r_sm}}"
            layout = row; align = center; justify = center
            icon (src = "close") { width = 7.5px; height = 7.5px; color = "{{= vars.d_muted}}" }
          }
        }
      }
      row { width = 100%; height = 22px; padding = 2px; gap = 2px; background = "{{= vars.d_well}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .55px; borderColor = "{{= vars.d_border}}"
        button "{{i18n.ui.keybinds_filter_all}}" (id = "kb-filter-all", action = "ui-set:keybindFilter:all", style = "nc-seg-tab") {
          borderWidth = "{{= ui.keybindFilter!='bound' && ui.keybindFilter!='conflicts' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"
          background = "{{= ui.keybindFilter!='bound' && ui.keybindFilter!='conflicts' ? vars.t_on_solid : '#00000000'}}"
          color = "{{= ui.keybindFilter!='bound' && ui.keybindFilter!='conflicts' ? vars.d_text : vars.d_muted}}"
        }
        button "{{i18n.ui.keybinds_filter_bound}} ({{keybindsTotalBound}})" (id = "kb-filter-bound", action = "ui-set:keybindFilter:bound", style = "nc-seg-tab") {
          borderWidth = "{{= ui.keybindFilter=='bound' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"
          background = "{{= ui.keybindFilter=='bound' ? vars.t_on_solid : '#00000000'}}"
          color = "{{= ui.keybindFilter=='bound' ? vars.d_text : vars.d_muted}}"
        }
        button "{{i18n.ui.keybinds_filter_conflicts}} ({{keybindsConflictCount}})" (id = "kb-filter-conflicts", action = "ui-set:keybindFilter:conflicts", style = "nc-seg-tab") {
          borderWidth = "{{= ui.keybindFilter=='conflicts' ? .55 : 0}}"; borderColor = "{{= keybindsConflictCount>0 ? alphaColor(vars.d_warn,.55) : vars.t_on_border}}"
          background = "{{= ui.keybindFilter=='conflicts' ? (keybindsConflictCount>0 ? alphaColor(vars.d_warn,.18) : vars.t_on_solid) : '#00000000'}}"
          color = "{{= keybindsConflictCount>0 ? vars.d_warn : ui.keybindFilter=='conflicts' ? vars.d_text : vars.d_muted}}"
        }
      }
      row (if = "{{= len(bindingCapture)>0}}") {
        width = 100%; height = 22px; padding = "0px 8px"; gap = 6px; align = center
        background = "{{= alphaColor(vars.d_accent,.14)}}"; borderRadius = "{{= vars.r_ctrl}}"; borderWidth = .55px; borderColor = "{{= vars.d_accent}}"
        icon (src = "studio-bind") { width = 9px; height = 9px; color = "{{= vars.d_text}}" }
        text "{{i18n.ui.press_a_key}}  ·  {{i18n.ui.escape_cancels_delete_unbinds}}" { grow = 1; height = 100%; fontSize = 6.5px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
      }
      panel (if = "keybindsAllEmpty", style = "nc-card") { padding = "16px 12px"; align = center; gap = 5px
        icon (src = "{{= ui.keybindFilter=='conflicts' ? 'check' : 'keystrokes'}}") { width = 14px; height = 14px; color = "{{= ui.keybindFilter=='conflicts' ? '#10B981' : vars.d_muted}}" }
        text "{{= ui.keybindFilter=='conflicts' ? i18n.ui.keybinds_no_conflicts : i18n.ui.no_results}}" { height = 12px; fontSize = 7.3px; fontFamily = studio-sans-medium; textAlign = center; color = "{{= vars.d_text}}" }
      }
      text "{{i18n.ui.keybinds_system}}" (if = "!systemKeybindsEmpty", style = "nc-section")
      repeat (if = "!systemKeybindsEmpty", source = "systemKeybinds", as = "kb", key = "{{kb.id}}") {
        width = 100%; layout = grid; columns = 2; minCellWidth = 175px; gap = 6px; padding = 0px
        panel (style = "nc-kb-card") {
          borderColor = "{{= kb.capturing ? vars.d_accent : kb.conflict ? vars.d_warn : vars.d_border}}"
          background = "{{= kb.capturing ? alphaColor(vars.d_accent,.1) : vars.d_raised}}"
          button (id = "kb-{{kb.id}}", action = "bind-key:{{kb.id}}") {
            grow = 1; height = 100%; layout = row; align = center; gap = 6px; padding = 0px; background = #00000000; borderWidth = 0px; pressScale = .99
            hover { background = #00000000 }
            panel (style = "nc-setting-icon") { width = 20px; height = 20px; icon (src = "{{kb.icon}}") { width = 9.5px; height = 9.5px; color = "{{= kb.bound ? vars.d_text : vars.d_muted}}" } }
            column { grow = 1; height = 100%; justify = center; gap = 1.5px; overflow = hidden
              text "{{kb.label}}" { height = 9.5px; fontSize = 7px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
              text "{{kb.category}}" { height = 7.5px; fontSize = 5.7px; color = "{{= vars.d_muted}}" }
            }
            text "{{kb.keyLabel}}" (style = "nc-keycap") {
              color = "{{= kb.capturing ? vars.d_text : kb.conflict ? vars.d_warn : kb.bound ? vars.d_text : vars.d_muted}}"
              borderColor = "{{= kb.capturing ? vars.d_accent : kb.conflict ? vars.d_warn : kb.bound ? alphaColor(vars.d_text,.2) : vars.d_border}}"
            }
          }
          button (if = "kb.bound", id = "kb-unbind-{{kb.id}}", action = "unbind-key:{{kb.id}}", style = "nc-mini-icon", tooltip = "{{i18n.ui.unbind}}") {
            width = 16px; height = 16px; background = #00000000; borderWidth = 0px
            icon (src = "close") { width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" }
          }
        }
      }
      text "{{i18n.ui.keybinds_modules}}" (if = "!moduleKeybindsEmpty", style = "nc-section") { padding = "4px 0px 0px 0px" }
      repeat (if = "!moduleKeybindsEmpty", source = "moduleKeybinds", as = "kb", key = "{{kb.id}}") {
        width = 100%; layout = grid; columns = 2; minCellWidth = 175px; gap = 6px; padding = "0px 0px 8px 0px"
        panel (style = "nc-kb-card") {
          borderColor = "{{= kb.capturing ? vars.d_accent : kb.conflict ? vars.d_warn : vars.d_border}}"
          background = "{{= kb.capturing ? alphaColor(vars.d_accent,.1) : vars.d_raised}}"
          button (id = "kb-mod-{{kb.id}}", action = "bind-module:{{kb.id}}") {
            grow = 1; height = 100%; layout = row; align = center; gap = 6px; padding = 0px; background = #00000000; borderWidth = 0px; pressScale = .99
            hover { background = #00000000 }
            panel (style = "nc-setting-icon") { width = 20px; height = 20px; icon (src = "{{kb.icon}}") { width = 9.5px; height = 9.5px; color = "{{= kb.bound ? vars.d_text : vars.d_muted}}" } }
            column { grow = 1; height = 100%; justify = center; gap = 1.5px; overflow = hidden
              text "{{kb.label}}" { height = 9.5px; fontSize = 7px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
              text "{{kb.category}}" { height = 7.5px; fontSize = 5.7px; color = "{{= vars.d_muted}}" }
            }
            text "{{kb.keyLabel}}" (style = "nc-keycap") {
              color = "{{= kb.capturing ? vars.d_text : kb.conflict ? vars.d_warn : kb.bound ? vars.d_text : vars.d_muted}}"
              borderColor = "{{= kb.capturing ? vars.d_accent : kb.conflict ? vars.d_warn : kb.bound ? alphaColor(vars.d_text,.2) : vars.d_border}}"
            }
          }
          button (if = "kb.bound", id = "kb-unbind-mod-{{kb.id}}", action = "unbind-key:module:{{kb.id}}", style = "nc-mini-icon", tooltip = "{{i18n.ui.unbind}}") {
            width = 16px; height = 16px; background = #00000000; borderWidth = 0px
            icon (src = "close") { width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" }
          }
        }
      }
    }

    column (id = "profiles-list", if = "{{= page=='settings' && ui.settingsSection=='profiles'}}", style = "nc-scroll") { gap = 8px
      row (style = "nc-actions") { gap = 5px
        panel (if = "{{= boxWidth>=260}}") { grow = 1; height = 24px; layout = absolute
          input (id = "profile-search", bind = "ui.profileSearch", placeholder = "{{i18n.ui.profile_search}}", maxlength = "48") {
            position = absolute; x = 0px; y = 0px; width = 100%; height = 24px
            padding = "0px 22px 0px 24px"; borderRadius = "{{= vars.r_ctrl}}"; fontSize = 7px
          }
          icon (src = "search") { position = absolute; x = 8px; y = 7.5px; width = 9px; height = 9px; color = "{{= vars.d_muted}}" }
          button (id = "profile-search-clear", if = "{{= len(ui.profileSearch)>0}}", action = "ui-set:profileSearch:") {
            position = absolute; right = 4px; y = 4px; width = 16px; height = 16px; padding = 0px; borderRadius = "{{= vars.r_sm}}"
            layout = row; align = center; justify = center
            icon (src = "close") { width = 7.5px; height = 7.5px; color = "{{= vars.d_muted}}" }
          }
        }
        button (id = "create-profile", action = "ui-toggle:profileCreateOpen", style = "nc-btn nc-btn-primary") {
          grow = "{{= boxWidth<260 ? 1 : 0}}"; width = "{{= boxWidth<260 ? 0 : 84}}"; height = 24px; padding = "0px 9px"
          icon (src = "plus") { width = 8.5px; height = 8.5px; color = "{{= vars.d_on_accent}}" }
          text "{{i18n.ui.save}}" { fontSize = 6.9px; fontFamily = studio-sans-medium; color = "{{= vars.d_on_accent}}" }
        }
        button (id = "copy-profile", action = "profile-export", style = "nc-icon-btn", tooltip = "{{i18n.ui.copy_profile}}") { width = 26px; icon (src = "copy") { width = 9.5px; height = 9.5px; color = "{{= vars.d_text}}" } }
        button (id = "paste-profile", action = "profile-import", style = "nc-icon-btn", tooltip = "{{i18n.ui.paste_profile}}") { width = 26px; icon (src = "paste") { width = 9.5px; height = 9.5px; color = "{{= vars.d_text}}" } }
      }
      panel (if = "profilesEmpty", style = "nc-card") { padding = "16px 14px"; gap = 7px; align = center
        panel (style = "nc-setting-icon") { width = 28px; height = 28px; borderRadius = "{{= vars.r_ctrl}}"; icon (src = "layers") { width = 13px; height = 13px; color = "{{= vars.d_muted}}" } }
        text "{{i18n.ui.no_profiles}}" { height = 12px; fontSize = 7.8px; fontFamily = studio-sans-medium; textAlign = center; color = "{{= vars.d_text}}" }
        text "{{i18n.ui.no_profiles_hint}}" (style = "nc-caption") { width = 100%; height = 20px; textAlign = center; textOverflow = wrap }
        row { width = "{{= min(210,boxWidth)}}"; height = 22px; gap = 5px
          button "{{i18n.ui.profile_create_first}}" (action = "ui-set:profileCreateOpen:true", style = "nc-btn nc-btn-primary") { height = 22px; fontSize = 6.6px }
          button "{{i18n.ui.paste}}" (action = "profile-import", style = "nc-btn") { height = 22px; fontSize = 6.6px }
        }
      }
      text "{{i18n.ui.no_results}}" (if = "profilesSearchEmpty", style = "nc-caption") { height = 28px; fontSize = 7.1px; textAlign = center }
      repeat (source = "profiles", as = "profile", key = "{{profile.name}}") {
        width = 100%; layout = grid; columns = 2; minCellWidth = 175px; gap = 7px; padding = "0px 0px 8px 0px"
        panel (style = "nc-profile-card") {
          background = "{{= profile.active ? lerpColor(vars.d_raised,vars.d_text,.045) : vars.d_raised}}"
          borderColor = "{{= profile.deleting ? vars.d_danger : profile.active ? vars.d_accent : vars.d_border}}"
          row { width = 100%; height = 18px; align = center; gap = 5px
            panel (style = "nc-setting-icon") { width = 18px; height = 18px; icon (src = "layers") { width = 9px; height = 9px; color = "{{= profile.active ? vars.d_text : vars.d_muted}}" } }
            text "{{profile.name}}" { grow = 1; height = 12px; fontSize = 7.7px; fontFamily = studio-sans-medium; color = "{{= vars.d_text}}" }
            text "{{i18n.ui.profile_active}}" (if = "profile.active", style = "nc-badge") { background = "{{= alphaColor(vars.d_accent,.16)}}"; color = "{{= vars.d_text}}" }
            row (if = "profile.hasColors") { height = 10px; gap = 2px; align = center
              circle { width = 6px; height = 6px; fill = "{{= profile.colorBg}}"; stroke = "{{= vars.d_border}}"; strokeWidth = .45px }
              circle { width = 6px; height = 6px; fill = "{{= profile.colorSurface}}"; stroke = "{{= vars.d_border}}"; strokeWidth = .45px }
              circle { width = 6px; height = 6px; fill = "{{= profile.colorAccent}}"; stroke = "{{= vars.d_border}}"; strokeWidth = .45px }
            }
          }
          text "{{profile.meta}}" (style = "nc-caption") { width = 100%; height = 9.5px }
          row (if = "!profile.deleting") { width = 100%; height = 22px; gap = 4px; align = center
            button "{{i18n.ui.load}}" (id = "load-profile.{{profile.name}}", action = "profile-load:{{profile.name}}", style = "nc-btn") {
              grow = 1; height = 22px; fontSize = 6.7px
              background = "{{= profile.active ? vars.d_well : vars.d_pill_bg}}"
            }
            button (if = "profile.active", id = "update-profile.{{profile.name}}", action = "profile-update:{{profile.name}}", style = "nc-icon-btn", tooltip = "{{i18n.ui.profile_update}}") {
              width = 22px; height = 22px; icon (src = "save") { width = 8.5px; height = 8.5px; color = "{{= vars.d_text}}" }
            }
            button (id = "rename-profile.{{profile.name}}", action = "profile-rename-open:{{profile.name}}", style = "nc-icon-btn", tooltip = "{{i18n.ui.rename}}") {
              width = 22px; height = 22px; icon (src = "edit") { width = 8.5px; height = 8.5px; color = "{{= vars.d_muted}}" }
            }
            button (action = "profile-delete:{{profile.name}}", style = "nc-icon-btn", tooltip = "{{i18n.ui.delete}}") {
              width = 22px; height = 22px; icon (src = "trash") { width = 8.5px; height = 8.5px; color = "{{= vars.d_danger}}" }
            }
          }
          row (if = "profile.deleting") { width = 100%; height = 22px; gap = 4px; align = center
            button "{{i18n.ui.delete}}" (action = "profile-delete-confirm", style = "nc-btn") {
              grow = 1; height = 22px; fontSize = 6.6px; background = "#E5565624"; borderColor = "#E5565666"; color = "{{= vars.d_danger}}"
            }
            button "{{i18n.ui.cancel}}" (action = "profile-delete-cancel", style = "nc-btn") {
              grow = 1; height = 22px; fontSize = 6.6px
            }
          }
        }
      }
    }
  }

  panel (id = "create-profile-modal", if = "ui.profileCreateOpen", dismiss-action = "ui-set:profileCreateOpen:false", style = "nc-modal") {
    row (style = "nc-modal-head") {
      text "{{i18n.ui.save}}" (style = "nc-modal-title")
      button (action = "ui-set:profileCreateOpen:false", style = "nc-wp-close") { icon (src = "close") { width = 8px; height = 8px; color = "{{= vars.d_muted}}" } }
    }
    input (id = "profile-name", bind = "ui.profileName", placeholder = "{{i18n.ui.enter_a_profile_name}}", maxlength = "32")
    button "{{i18n.ui.save}}" (id = "save-profile", style = "nc-btn nc-btn-primary", action = "sequence:profile-save;ui-set:profileCreateOpen:false") { width = 100%; grow = 0 }
  }

  panel (id = "rename-profile-modal", if = "{{= len(ui.profileRenameTarget)>0}}", dismiss-action = "profile-rename-cancel", style = "nc-modal") {
    row (style = "nc-modal-head") {
      text "{{i18n.ui.rename}}" (style = "nc-modal-title")
      button (action = "profile-rename-cancel", style = "nc-wp-close") { icon (src = "close") { width = 8px; height = 8px; color = "{{= vars.d_muted}}" } }
    }
    input (id = "profile-rename-input", bind = "ui.profileRenameDraft", placeholder = "{{i18n.ui.enter_a_profile_name}}", maxlength = "32")
    row (style = "nc-actions") {
      button "{{i18n.ui.cancel}}" (id = "profile-rename-cancel", style = "nc-btn", action = "profile-rename-cancel")
      button "{{i18n.ui.apply}}" (id = "profile-rename-apply", style = "nc-btn nc-btn-primary", action = "profile-rename-apply")
    }
  }

  button (id = "waypoint-scrim", if = "{{= ui.waypointManager!='' && (page!='waypoints' || waypointStandalone)}}", action = "waypoint-manager-close", style = "nc-scrim")
  panel (id = "waypoint-manager", if = "{{= ui.waypointManager!='' && (page!='waypoints' || waypointStandalone)}}", style = "nc-wp-modal") {
    width = "{{= min(344,vars.m_w-16)}}"; height = "{{= min(ui.waypointManager=='list' ? 290 : 246,vars.m_h-16)}}"
    button (style = "nc-scrim", action = "waypoint-manager-noop") { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; zIndex = 0; background = #00000000 }
    column { position = relative; zIndex = 1; layout = column; width = 100%; height = 100%; gap = 6px
      row (style = "nc-modal-head") {
        icon (src = "nightclient-mark") { width = 8px; height = 8px; color = "{{= vars.d_text}}" }
        text "{{= ui.waypointManager=='list' ? i18n.waypoint.manager : ui.waypointManager=='edit' ? i18n.waypoint.edit : i18n.waypoint.create}}" (style = "nc-modal-title")
        button (id = "waypoint-manager-close", style = "nc-wp-close", action = "waypoint-manager-close", tooltip = "{{i18n.ui.close}}") { icon (src = "close") { width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" } }
      }
      row (if = "{{= ui.waypointManager=='list' && waypointInWorld}}", style = "nc-wp-world-bar") {
        icon (src = "world") { width = 8px; height = 8px; color = "{{= vars.d_muted}}" }
        text "{{currentWorldLabel}}" { grow = 1; height = 100%; fontSize = 6.4px; color = "{{= vars.d_muted}}" }
        row (style = "nc-wp-scope-tabs") {
          button "{{i18n.waypoint.scope_world}}" (id = "waypoint-manager-scope-world", style = "nc-wp-scope-tab", action = "sequence:ui-set:waypointScope:world;ui-set:waypointDeleteConfirm:false") { background = "{{= ui.waypointScope!='all' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.waypointScope!='all' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.waypoint.scope_all}}" (id = "waypoint-manager-scope-all", style = "nc-wp-scope-tab", action = "sequence:ui-set:waypointScope:all;ui-set:waypointDeleteConfirm:false") { background = "{{= ui.waypointScope=='all' ? vars.d_hover : '#00000000'}}"; color = "{{= ui.waypointScope=='all' ? vars.d_text : vars.d_muted}}" }
        }
      }
      column (if = "ui.waypointManager=='list'", style = "nc-wp-scroll") {
        text "{{i18n.waypoint.empty}}" (if = "markersEmpty", style = "nc-caption")
        repeat (source = "savedWaypoints", as = "marker", key = "{{marker.id}}") {
          row (style = "nc-wp-row") {
            rect (style = "nc-wp-swatch") { fill = "{{= marker.color}}" }
            column (style = "nc-wp-copy") {
              text "{{marker.name}}" (style = "nc-wp-name")
              text "{{marker.meta}}" (style = "nc-wp-meta")
            }
            button (if = "marker.otherWorld", id = "waypoint-manager-bind-{{marker.id}}", style = "nc-wp-icon", action = "waypoint-bind-world:{{marker.id}}", tooltip = "{{i18n.waypoint.bind_current_world}}") { icon (src = "link") { width = 6px; height = 6px; color = "{{= vars.d_accent}}" } }
            button (style = "nc-wp-icon", action = "waypoint-visibility:{{marker.id}}", tooltip = "{{i18n.ui.visibility}}") { icon (src = "{{= marker.visible ? 'eye' : 'minus'}}") { width = 6px; height = 6px; color = "{{= marker.visible ? vars.d_text : vars.d_muted}}" } }
            button (id = "waypoint-manager-edit-{{marker.id}}", style = "nc-wp-icon", action = "waypoint-edit:{{marker.id}}", tooltip = "{{i18n.ui.rename}}") { icon (src = "edit") { width = 6px; height = 6px; color = "{{= vars.d_muted}}" } }
            button (style = "nc-wp-icon", action = "waypoint-remove:{{marker.id}}", tooltip = "{{i18n.ui.delete}}") { icon (src = "trash") { width = 6px; height = 6px; color = "{{= vars.d_danger}}" } }
          }
        }
      }
      column (if = "{{= ui.waypointManager=='create' || ui.waypointManager=='edit'}}", style = "nc-wp-form") {
        column (style = "nc-wp-field") {
          text "{{i18n.waypoint.name_optional}}" (style = "nc-wp-label")
          input (id = "waypoint-draft-name", bind = "ui.waypointDraftName", maxlength = "32", placeholder = "{{i18n.ui.waypoint_name_hint}}") { height = 22px }
        }
        row { height = 34px; width = 100%; gap = 4px
          column (style = "nc-wp-field") { grow = 1; text "X" (style = "nc-wp-label"); input (id = "waypoint-draft-x", bind = "ui.waypointDraftX", maxlength = "20") { height = 22px; fontFamily = geist-mono } }
          column (style = "nc-wp-field") { grow = 1; text "Y" (style = "nc-wp-label"); input (id = "waypoint-draft-y", bind = "ui.waypointDraftY", maxlength = "20") { height = 22px; fontFamily = geist-mono } }
          column (style = "nc-wp-field") { grow = 1; text "Z" (style = "nc-wp-label"); input (id = "waypoint-draft-z", bind = "ui.waypointDraftZ", maxlength = "20") { height = 22px; fontFamily = geist-mono } }
        }
        column (style = "nc-wp-field", if = "ui.waypointManager=='edit'") {
          text "{{i18n.waypoint.dimension}}" (style = "nc-wp-label")
          text "{{ui.waypointDraftDimension}}" (style = "nc-caption") { height = 12px; fontSize = 7px }
        }
        row (style = "nc-wp-color-row") {
          text "{{i18n.waypoint.color}}" (style = "nc-wp-label") { grow = 1; height = 100% }
          rect (style = "nc-wp-color") { fill = "{{= ui.waypointDraftColor}}"; stroke = "{{= vars.d_border_hi}}"; strokeWidth = .55px }
          button "{{i18n.waypoint.random_color}}" (id = "waypoint-shuffle", style = "nc-btn", action = "waypoint-shuffle-color") { grow = 0; width = 96px; height = 22px }
        }
      }
      row (style = "nc-wp-footer") {
        button "{{i18n.waypoint.create}}" (if = "ui.waypointManager=='list'", id = "waypoint-create", style = "nc-btn nc-btn-primary", action = "waypoint-create-open")
        button "{{= ui.waypointDeleteConfirm ? i18n.waypoint.delete_all_confirm : i18n.waypoint.delete_all}}" (if = "ui.waypointManager=='list'", id = "waypoint-delete-all", style = "nc-btn", action = "waypoint-delete-all") { color = "{{= vars.d_danger}}" }
        button "{{i18n.ui.cancel}}" (if = "{{= ui.waypointManager=='create' || ui.waypointManager=='edit'}}", id = "waypoint-cancel", style = "nc-btn", action = "waypoint-cancel")
        button "{{i18n.ui.apply}}" (if = "{{= ui.waypointManager=='create' || ui.waypointManager=='edit'}}", id = "waypoint-apply", style = "nc-btn nc-btn-primary", action = "waypoint-apply")
      }
    }
  }

  button (id = "account-scrim", if = "{{= ui.accountManager!=''}}", action = "account-manager-close", style = "nc-acc-scrim")
  panel (id = "account-manager", if = "{{= ui.accountManager!=''}}", style = "nc-acc-modal") {
    width = "{{= min(ui.accountManager!='list' ? 324 : accountSwitcher.layout=='classic' ? 364 : 468, viewportWidth - 20)}}"
    height = "{{= min(ui.accountManager!='list' ? 242 : accountSwitcher.layout=='classic' ? 298 : 310, viewportHeight - 20)}}"
    button (style = "nc-acc-scrim", action = "account-manager-noop") { position = absolute; x = 0px; y = 0px; width = 100%; height = 100%; zIndex = 0; background = #00000000 }
    column { position = relative; zIndex = 1; layout = column; width = 100%; height = 100%; gap = 7px
      row (style = "nc-modal-head") {
        icon (src = "user") { width = 9px; height = 9px; color = "{{= vars.d_accent}}" }
        text "{{= ui.accountManager=='create' ? i18n.accounts.create_title : ui.accountManager=='edit' ? i18n.accounts.edit_title : i18n.accounts.title}}" (style = "nc-modal-title")
        row (if = "ui.accountManager=='list'", style = "nc-acc-mode-tabs") {
          button "{{i18n.accounts.mode_modern}}" (id = "account-mode-modern", style = "nc-acc-mode-tab", action = "account-layout-modern", tooltip = "{{i18n.accounts.mode_tooltip}}") { borderWidth = "{{= accountSwitcher.layout!='classic' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= accountSwitcher.layout!='classic' ? vars.t_on_solid : '#00000000'}}"; color = "{{= accountSwitcher.layout!='classic' ? vars.d_text : vars.d_muted}}" }
          button "{{i18n.accounts.mode_classic}}" (id = "account-mode-classic", style = "nc-acc-mode-tab", action = "account-layout-classic", tooltip = "{{i18n.accounts.mode_tooltip}}") { borderWidth = "{{= accountSwitcher.layout=='classic' ? .55 : 0}}"; borderColor = "{{= vars.t_on_border}}"; background = "{{= accountSwitcher.layout=='classic' ? vars.t_on_solid : '#00000000'}}"; color = "{{= accountSwitcher.layout=='classic' ? vars.d_text : vars.d_muted}}" }
        }
        button (id = "account-manager-close", style = "nc-wp-close", action = "account-manager-close", tooltip = "{{i18n.ui.close}}") { icon (src = "close") { width = 6.5px; height = 6.5px; color = "{{= vars.d_muted}}" } }
      }
      row (if = "{{= accountError!=''}}") { width = 100%; height = 17px; padding = "0px 8px"; background = "#E5565624"; borderRadius = "{{= vars.r_sm}}"; align = center; text "{{accountError}}" { width = 100%; height = 10px; fontSize = 6.3px; color = "{{= vars.d_danger}}" } }
      row (id = "account-modern-body", if = "{{= ui.accountManager=='list' && accountSwitcher.layout!='classic'}}") { width = 100%; height = 0px; grow = 1; gap = 9px
        column (id = "account-modern-stage", style = "nc-acc-stage") {
          row { width = 100%; height = 15px; align = center; gap = 5px
            circle { width = 6px; height = 6px; fill = "{{= accountSelectedIsLauncher ? vars.d_pos : vars.d_warn}}" }
            text "{{= accountSelectedIsLauncher ? i18n.accounts.launcher_badge : i18n.accounts.offline_badge}}" { grow = 1; height = 10px; fontSize = 6.3px; fontFamily = studio-sans-medium; color = "{{= accountSelectedIsLauncher ? vars.d_pos : vars.d_warn}}" }
            text "{{i18n.accounts.active_badge}}" (if = "accountSelectedActive", style = "nc-acc-pill") { background = "{{= alphaColor(vars.d_accent,.14)}}"; color = "{{= vars.d_text}}" }
          }
          player-preview (id = "account-3d-preview", source = "{{accountSelectedSkin}}") { width = 100%; height = 0px; grow = 1 }
          text "{{accountSelectedName}}" (id = "account-stage-name") { width = 100%; height = 12px; fontSize = 8.4px; fontFamily = studio-sans-medium; textAlign = center }
          text "{{accountSelectedMeta}}" { width = 100%; height = 10px; fontFamily = geist-mono; fontSize = 5.6px; color = "{{= vars.d_muted}}"; textAlign = center }
          button "{{= accountSelectedIsLauncher ? i18n.accounts.restore_btn : i18n.accounts.switch_btn}}" (id = "account-modern-switch", style = "nc-btn nc-btn-primary", action = "account-switch-selected") { width = 100%; height = 22px; grow = 0; fontSize = 6.8px }
          button "{{i18n.accounts.reconnect_btn}}" (if = "accountCanReconnect", id = "account-modern-reconnect", style = "nc-btn", action = "account-reconnect", tooltip = "{{accountServerLabel}}") { width = 100%; height = 20px; grow = 0; fontSize = 6.5px }
        }
        column (id = "account-modern-list-col") { grow = 1; height = 100%; gap = 6px
          row { width = 100%; height = 24px; gap = 4px; align = center
            input (id = "account-search", bind = "ui.accountSearch", placeholder = "{{i18n.accounts.search_placeholder}}", maxlength = "16") { grow = 1; height = 24px; fontSize = 7px }
            button "{{i18n.accounts.quick_switch}}" (id = "account-quick-btn", style = "nc-btn", action = "account-quick-switch") { grow = 0; width = 44px; height = 24px; fontSize = 6.5px }
            button (id = "account-random-btn", style = "nc-icon-btn", action = "account-random-nick", tooltip = "{{i18n.accounts.random_btn}}") { icon (src = "reset") { width = 9px; height = 9px; color = "{{= vars.d_muted}}" } }
            button (id = "account-add-btn", style = "nc-icon-btn", action = "account-create-open", tooltip = "{{i18n.accounts.add_btn}}") { background = "{{= alphaColor(vars.d_accent,.12)}}"; borderColor = "{{= vars.d_border_hi}}"; icon (src = "plus") { width = 9px; height = 9px; color = "{{= vars.d_text}}" } }
          }
          button (id = "account-launcher-card", style = "nc-acc-row", action = "account-launcher-select", secondary-action = "account-launcher-restore") {
            borderColor = "{{= accountSelectedIsLauncher ? vars.d_accent : accountIsLauncher ? vars.d_pos : vars.d_border}}"
            background = "{{= accountSelectedIsLauncher ? vars.d_raised_hi : vars.d_raised}}"
            panel (style = "nc-acc-face-frame") { account-face (source = "{{accountLauncherSkin}}", style = "nc-acc-face") }
            column (style = "nc-wp-copy") { text "{{accountLauncherName}}" (style = "nc-wp-name"); text "{{i18n.accounts.launcher_title}}" (style = "nc-wp-meta") }
            text "{{= accountIsLauncher ? i18n.accounts.active_badge : i18n.accounts.launcher_badge}}" (style = "nc-acc-pill") { background = "{{= alphaColor(vars.d_pos,.16)}}"; color = "{{= vars.d_pos}}" }
            button (if = "!accountIsLauncher", id = "account-launcher-restore-btn", style = "nc-acc-icon", action = "account-launcher-restore", tooltip = "{{i18n.accounts.restore_btn}}") { icon (src = "check") { width = 7px; height = 7px; color = "{{= vars.d_pos}}" } }
          }
          column (id = "account-scroll-modern", style = "nc-wp-scroll") {
            text "{{i18n.accounts.empty}}" (if = "accountsEmpty", style = "nc-caption") { width = 100%; height = 26px; textAlign = center }
            text "{{i18n.accounts.empty_search}}" (if = "accountsSearchEmpty", style = "nc-caption") { width = 100%; height = 22px; textAlign = center }
            repeat (source = "savedAccounts", as = "account", key = "{{account.id}}") {
              button (id = "account-row-{{account.id}}", style = "nc-acc-row", action = "account-select:{{account.id}}", secondary-action = "account-switch:{{account.id}}") {
                borderColor = "{{= account.selected ? vars.d_accent : account.active ? vars.d_border_hi : vars.d_border}}"
                background = "{{= account.selected ? vars.d_raised_hi : vars.d_raised}}"
                panel (style = "nc-acc-face-frame") { account-face (source = "{{account.skinSource}}", style = "nc-acc-face") }
                column (style = "nc-wp-copy") { text "{{account.displayName}}" (style = "nc-wp-name") { color = "{{= account.active ? vars.d_text : vars.d_subtle}}" }; text "{{account.meta}}" (style = "nc-wp-meta") }
                text "{{i18n.accounts.active_badge}}" (if = "account.active", style = "nc-acc-pill") { background = "{{= alphaColor(vars.d_accent,.14)}}"; color = "{{= vars.d_text}}" }
                button (if = "!account.active", id = "account-use-{{account.id}}", style = "nc-acc-icon", action = "account-switch:{{account.id}}", tooltip = "{{i18n.accounts.switch_btn}}") { icon (src = "check") { width = 7px; height = 7px; color = "{{= vars.d_text}}" } }
                button (id = "account-pin-{{account.id}}", style = "nc-acc-icon", action = "account-pin:{{account.id}}", tooltip = "{{= account.pinned ? i18n.accounts.unpin_btn : i18n.accounts.pin_btn}}") { icon (src = "anchor") { width = 7px; height = 7px; color = "{{= account.pinned ? vars.d_text : vars.d_muted}}" } }
                button (id = "account-edit-{{account.id}}", style = "nc-acc-icon", action = "account-edit:{{account.id}}", tooltip = "{{i18n.accounts.edit_btn}}") { icon (src = "edit") { width = 7px; height = 7px; color = "{{= vars.d_muted}}" } }
                button (id = "account-del-{{account.id}}", style = "nc-acc-icon", action = "account-remove:{{account.id}}", tooltip = "{{i18n.accounts.delete_btn}}") { icon (src = "trash") { width = 7px; height = 7px; color = "{{= vars.d_danger}}" } }
              }
            }
          }
        }
      }
      column (id = "account-classic-body", if = "{{= ui.accountManager=='list' && accountSwitcher.layout=='classic'}}") { width = 100%; height = 0px; grow = 1; gap = 6px
        row { width = 100%; height = 24px; gap = 4px; align = center
          input (id = "account-search-classic", bind = "ui.accountSearch", placeholder = "{{i18n.accounts.search_placeholder}}", maxlength = "16") { grow = 1; height = 24px; fontSize = 7px }
          button "{{i18n.accounts.quick_switch}}" (id = "account-quick-classic", style = "nc-btn", action = "account-quick-switch") { grow = 0; width = 44px; height = 24px; fontSize = 6.5px }
        }
        column (id = "account-scroll-classic", style = "nc-wp-scroll") {
          button (id = "account-launcher-classic", style = "nc-acc-row", action = "account-launcher-select", secondary-action = "account-launcher-restore") {
            borderColor = "{{= accountSelectedIsLauncher ? vars.d_accent : vars.d_border}}"
            background = "{{= accountSelectedIsLauncher ? vars.d_raised_hi : vars.d_raised}}"
            panel (style = "nc-acc-face-frame") { account-face (source = "{{accountLauncherSkin}}", style = "nc-acc-face") }
            column (style = "nc-wp-copy") { text "{{accountLauncherName}}" (style = "nc-wp-name"); text "{{i18n.accounts.launcher_title}}" (style = "nc-wp-meta") }
            text "{{= accountIsLauncher ? i18n.accounts.active_badge : i18n.accounts.launcher_badge}}" (style = "nc-acc-pill") { background = "{{= alphaColor(vars.d_pos,.16)}}"; color = "{{= vars.d_pos}}" }
          }
          repeat (source = "savedAccounts", as = "account", key = "{{account.id}}") {
            button (id = "account-classic-row-{{account.id}}", style = "nc-acc-row", action = "account-select:{{account.id}}", secondary-action = "account-switch:{{account.id}}") {
              borderColor = "{{= account.selected ? vars.d_accent : vars.d_border}}"
              background = "{{= account.selected ? vars.d_raised_hi : vars.d_raised}}"
              panel (style = "nc-acc-face-frame") { account-face (source = "{{account.skinSource}}", style = "nc-acc-face") }
              column (style = "nc-wp-copy") { text "{{account.displayName}}" (style = "nc-wp-name"); text "{{account.meta}}" (style = "nc-wp-meta") }
              text "{{i18n.accounts.active_badge}}" (if = "account.active", style = "nc-acc-pill") { background = "{{= alphaColor(vars.d_accent,.14)}}"; color = "{{= vars.d_text}}" }
            }
          }
        }
        row (style = "nc-wp-footer") { gap = 4px
          button "{{= accountSelectedIsLauncher ? i18n.accounts.restore_btn : i18n.accounts.switch_btn}}" (id = "account-classic-switch", style = "nc-btn nc-btn-primary", action = "account-switch-selected") { height = 23px; fontSize = 6.7px }
          button "{{i18n.accounts.add_btn}}" (id = "account-classic-add", style = "nc-btn", action = "account-create-open") { height = 23px; fontSize = 6.7px }
          button "{{i18n.accounts.edit_btn}}" (if = "!accountSelectedIsLauncher", id = "account-classic-edit", style = "nc-btn", action = "account-edit-selected") { height = 23px; fontSize = 6.7px }
          button "{{i18n.accounts.delete_btn}}" (if = "!accountSelectedIsLauncher", id = "account-classic-delete", style = "nc-btn", action = "account-delete-selected") { height = 23px; fontSize = 6.7px; color = "{{= vars.d_danger}}" }
        }
      }
      column (id = "account-form-body", if = "{{= ui.accountManager=='create' || ui.accountManager=='edit'}}", style = "nc-wp-form") {
        column (style = "nc-wp-field") {
          text "{{i18n.accounts.name_label}}" (style = "nc-wp-label")
          row { width = 100%; height = 22px; gap = 4px; align = center
            input (id = "account-draft-name", bind = "ui.accountDraftName", maxlength = "16", placeholder = "{{i18n.accounts.name_placeholder}}") { grow = 1; height = 22px }
            button "{{i18n.accounts.random_btn}}" (id = "account-draft-random", style = "nc-btn", action = "account-random-nick") { grow = 0; width = 68px; height = 22px; fontSize = 6.4px }
          }
        }
        column (style = "nc-wp-field") { text "{{i18n.accounts.note_label}}" (style = "nc-wp-label"); input (id = "account-draft-note", bind = "ui.accountDraftNote", maxlength = "32", placeholder = "{{i18n.accounts.note_placeholder}}") { height = 22px } }
        column (style = "nc-wp-field") { text "{{i18n.accounts.skin_label}}" (style = "nc-wp-label"); input (id = "account-draft-skin", bind = "ui.accountDraftSkin", maxlength = "16", placeholder = "{{i18n.accounts.skin_placeholder}}") { height = 22px } }
      }
      row (if = "{{= ui.accountManager=='create' || ui.accountManager=='edit'}}", style = "nc-wp-footer") {
        button "{{i18n.accounts.cancel_btn}}" (id = "account-form-cancel", style = "nc-btn", action = "account-cancel")
        button "{{i18n.accounts.save_btn}}" (id = "account-form-apply", style = "nc-btn nc-btn-primary", action = "account-apply")
      }
    }
  }
}
