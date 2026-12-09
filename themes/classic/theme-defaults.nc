defaults {
  themeName = "NightClient"
  background = #101216
  surface = #171A20
  raised = #22262F
  color = #F4F6FB
  muted = #A0A7B3
  accent = #F4F6FB
  secondaryAccent = #F4F6FB
  borderColor = #FFFFFF20
  borderRadius = 8px
  borderWidth = .6px
  backgroundOpacity = 94%
  surfaceOpacity = 100%
  raisedOpacity = 100%
  tintOpacity = -1
  blur = true
  blurRadius = 14px
  blurQuality = 3
  blurMix = 100%
  glassMix = -1
  accentGradient = 0
  fontSize = 8px
  fontTracking = 0px
  fontWeight = regular
  fontFamily = studio-sans
  grain = false
  grainAmount = .012
  grainScale = 1
  transitionDuration = 170ms
  enterDuration = 210ms
  exitDuration = 140ms
  easing = "cubic-bezier(0.22,1,0.36,1)"
  enterScale = .985
  hoverScale = 1
  pressScale = .98
  enterOpacity = 0%
  enterOffsetX = 0px
  enterOffsetY = 6px
  animateLayout = true
  animateValue = true
  animationStagger = 14ms
}

theme {
  let tnt-header-height = 28
  let tnt-row-height = 18
  let d-bg = "theme.mode=='custom' ? theme.background : theme.mode=='light' ? '#EFEFED' : '#101012'"
  let d-surface = "(theme.mode=='custom' || (setAlphaColor(theme.surface,1)!=setAlphaColor('#171A20',1) && setAlphaColor(theme.surface,1)!=setAlphaColor('#FFFFFF',1))) ? theme.surface : theme.mode=='light' ? '#FFFFFF' : '#17171A'"
  let d-raised = "theme.mode=='custom' ? theme.raised : theme.mode=='light' ? '#F9F9F7' : '#1E1E22'"
  let d-raised-hi = "theme.mode=='custom' ? lerpColor(theme.raised,theme.text,.045) : theme.mode=='light' ? '#FFFFFF' : '#242429'"
  let d-hover = "theme.mode=='custom' ? lerpColor(theme.raised,theme.text,.075) : theme.mode=='light' ? '#EFEFEC' : '#28282E'"
  let d-well = "theme.mode=='custom' ? lerpColor(theme.background,theme.surface,.35) : theme.mode=='light' ? '#E8E8E4' : '#121214'"
  let d-text = "theme.mode=='custom' ? theme.text : theme.mode=='light' ? '#18181B' : '#F2F2EF'"
  let d-subtle = "theme.mode=='custom' ? lerpColor(theme.text,theme.surface,.3) : theme.mode=='light' ? '#52525B' : '#A3A3AA'"
  let d-muted = "theme.mode=='custom' ? theme.muted : theme.mode=='light' ? '#71717A' : '#7C7C85'"
  let d-border = "theme.mode=='custom' ? alphaColor(theme.text,.1) : theme.mode=='light' ? '#18181B16' : '#FFFFFF14'"
  let d-border-hi = "theme.mode=='custom' ? alphaColor(theme.text,.18) : theme.mode=='light' ? '#18181B2C' : '#FFFFFF24'"
  let d-accent = "theme.mode=='custom' ? theme.accent : theme.mode=='light' ? '#18181B' : '#F2F2EF'"
  let d-on-accent = "theme.mode=='custom' ? (theme.accent==theme.text ? theme.background : '#FFFFFF') : theme.mode=='light' ? '#FAFAFA' : '#111113'"
  let d-sw-rim-on = "theme.mode=='custom' ? (theme.accent==theme.text ? '#070709' : lerpColor(theme.accent,'#000000',.25)) : theme.mode=='light' ? '#0F0F12' : '#070709'"
  let d-sw-rim-off = "theme.mode=='custom' ? lerpColor(theme.background,'#000000',.22) : theme.mode=='light' ? '#D4D4CF' : '#0B0B0D'"
  let d-sw-track-on = "theme.mode=='custom' ? (theme.accent==theme.text ? '#18181D' : theme.accent) : theme.mode=='light' ? '#26262B' : '#18181D'"
  let d-sw-track-off = "theme.mode=='custom' ? lerpColor(theme.surface,theme.raised,.35) : theme.mode=='light' ? '#EFEFEB' : '#1E1E23'"
  let d-sw-knob-on = "theme.mode=='custom' ? (theme.accent==theme.text ? theme.text : '#FFFFFF') : theme.mode=='light' ? '#3E3E45' : '#F8F8F5'"
  let d-sw-knob-off = "theme.mode=='custom' ? lerpColor(theme.raised,theme.text,.28) : theme.mode=='light' ? '#FFFFFF' : '#62626B'"
  let d-sw-knob-rim-on = "theme.mode=='custom' ? (theme.accent==theme.text ? lerpColor(theme.text,theme.surface,.14) : lerpColor('#FFFFFF',theme.accent,.12)) : theme.mode=='light' ? '#28282E' : '#DDDDD8'"
  let d-sw-knob-rim-off = "theme.mode=='custom' ? lerpColor(theme.raised,theme.text,.14) : theme.mode=='light' ? '#F2F2EF' : '#474750'"
  let h-surface = "(theme.mode=='custom' || (setAlphaColor(theme.surface,1)!=setAlphaColor('#171A20',1) && setAlphaColor(theme.surface,1)!=setAlphaColor('#FFFFFF',1))) ? alphaColor(theme.surface,.92) : theme.mode=='light' ? '#F6F6F3F0' : '#131317EB'"
  let h-raised = "theme.mode=='custom' ? alphaColor(theme.raised,.94) : theme.mode=='light' ? '#E7E7E2F2' : '#1E1E24F0'"
  let h-bg = "theme.mode=='custom' ? alphaColor(theme.background,.91) : theme.mode=='light' ? '#DFDFDAE8' : '#0B0B0EE8'"
  let r-card = "clamp(theme.radius,0,16)"
  let r-outer = "clamp(theme.radius>0 ? theme.radius+2 : 0,0,18)"
  let r-ctrl = "clamp(theme.radius*.75,0,12)"
  let r-sm = "clamp(theme.radius*.5,0,8)"
}
