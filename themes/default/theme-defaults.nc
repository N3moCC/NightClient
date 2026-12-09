defaults {
  themeName = "NightClient"
  background = #101216
  surface = #171A20
  raised = #22262F
  color = #F4F6FB
  muted = #A0A7B3
  accent = #F4F6FB
  secondaryAccent = #F4F6FB
  borderColor = #FFFFFF18
  borderRadius = 10px
  borderWidth = .65px
  backgroundOpacity = 100%
  surfaceOpacity = 100%
  raisedOpacity = 100%
  tintOpacity = -1
  blur = false
  blurRadius = 28px
  blurQuality = 4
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
  transitionDuration = 200ms
  enterDuration = 230ms
  exitDuration = 150ms
  easing = "spring-snappy"
  enterScale = .975
  hoverScale = 1
  pressScale = .98
  enterOpacity = 0%
  enterOffsetX = 0px
  enterOffsetY = 7px
  animateLayout = true
  animateValue = true
  animationStagger = 10ms
}

theme {
  let tnt-header-height = 28
  let tnt-row-height = 18

  // Smoked Obsidian Glass (Dark) & Frosted Porcelain (Light) — 1:1 with HTML styles.css
  let is-light = "theme.mode=='light' || (theme.mode=='custom' && isLightColor(theme.background))"
  let is-user-custom = "theme.mode=='custom' && theme.userCustom"
  let has-acc = "theme.mode=='custom' && theme.customAccentEnabled"
  let h-glass-o = "theme.backgroundOpacity"
  let d-bg = "vars.is_user_custom ? theme.background : vars.is_light ? '#F1F5FB' : '#0B0E16'"
  let d-surface = "vars.is_user_custom ? theme.surface : vars.is_light ? '#F1F5FB' : '#0D1019'"
  let d-card = "vars.is_user_custom ? alphaColor(theme.raised,theme.raisedOpacity) : alphaColor(vars.is_light ? '#FFFFFFEC' : '#151A26CC',theme.raisedOpacity)"
  let d-glass-deep = "vars.is_user_custom ? alphaColor(lerpColor(theme.background,'#000000',.25),.72) : (vars.is_light ? '#E6ECF7F2' : '#070A1190')"
  let d-well = "vars.is_user_custom ? alphaColor(lerpColor(theme.background,theme.surface,.35),.55) : (vars.is_light ? '#0F172A11' : '#04060B64')"
  let d-well-border = "vars.is_user_custom ? theme.border : (vars.is_light ? '#0F172A1E' : '#FFFFFF18')"
  let d-hairline = "vars.is_user_custom ? alphaColor(theme.text,.10) : (vars.is_light ? '#0F172A18' : '#FFFFFF15')"

  // Translucent glass tile layers (crisp OFF vs gleaming frosted ON in both Dark & Light!)
  let t-off = "vars.is_user_custom ? alphaColor(theme.raised,theme.raisedOpacity*.55) : (vars.is_light ? '#FFFFFFE2' : '#FFFFFF0B')"
  let t-off-hover = "vars.is_user_custom ? alphaColor(lerpColor(theme.raised,theme.text,.08),theme.raisedOpacity*.75) : (vars.is_light ? '#FFFFFFFA' : '#FFFFFF15')"
  let t-off-border = "vars.is_user_custom ? theme.border : (vars.is_light ? '#0F172A20' : '#FFFFFF16')"

  let t-on-top = "vars.has_acc ? (vars.is_light ? lerpColor('#FFFFFF',theme.accent,.14) : alphaColor(theme.accent,.22)) : (vars.is_light ? '#FFFFFFFF' : '#FFFFFF25')"
  let t-on-bot = "vars.has_acc ? (vars.is_light ? lerpColor('#F8FAFD',theme.accent,.06) : alphaColor(theme.accent,.09)) : (vars.is_light ? '#F8FBFFFA' : '#FFFFFF10')"
  let t-on-solid = "vars.has_acc ? (vars.is_light ? lerpColor('#FFFFFF',theme.accent,.12) : alphaColor(theme.accent,.16)) : (vars.is_user_custom ? alphaColor(lerpColor(theme.raised,theme.accent,.18),max(.22,theme.raisedOpacity*.85)) : (vars.is_light ? '#FFFFFFFA' : '#FFFFFF1A'))"
  let t-on-border = "vars.has_acc ? alphaColor(theme.accent, vars.is_light ? .42 : .42) : (vars.is_user_custom ? alphaColor(theme.text,.26) : (vars.is_light ? '#0F172A38' : '#FFFFFF36'))"
  let t-ring = "vars.has_acc ? alphaColor(theme.accent,.54) : (vars.is_user_custom ? alphaColor(theme.accent,.54) : (vars.is_light ? '#14172064' : '#F4F5F85C'))"

  let d-raised = "vars.is_user_custom ? alphaColor(theme.raised,theme.raisedOpacity) : alphaColor(vars.is_light ? '#FFFFFFCC' : '#FFFFFF0E',theme.raisedOpacity)"
  let d-raised-hi = "vars.is_user_custom ? alphaColor(lerpColor(theme.raised,theme.text,.10),theme.raisedOpacity) : (vars.is_light ? '#FFFFFFF5' : '#FFFFFF18')"
  let d-hover = "vars.is_user_custom ? alphaColor(lerpColor(theme.raised,theme.text,.14),theme.raisedOpacity) : (vars.is_light ? '#FFFFFFFF' : '#FFFFFF1E')"

  // High-contrast crisp opaque ink hierarchy (zero muddy mid-tones over bright Minecraft worlds!)
  let d-text = "vars.is_user_custom ? theme.text : vars.is_light ? '#11141D' : '#F5F6FA'"
  let d-text-off = "vars.is_user_custom ? lerpColor(theme.text,theme.surface,.14) : (vars.is_light ? '#1F2533' : '#E0E4F0')"
  let d-subtle = "vars.is_user_custom ? lerpColor(theme.text,theme.surface,.26) : (vars.is_light ? '#374054' : '#BFC6D7')"
  let d-muted = "vars.is_user_custom ? theme.muted : (vars.is_light ? '#505B73' : '#949CB0')"
  let d-muted-opaque = "vars.is_user_custom ? theme.muted : (vars.is_light ? '#505B73' : '#949CB0')"
  let d-dim = "vars.is_user_custom ? lerpColor(theme.muted,theme.surface,.32) : (vars.is_light ? '#6B768F' : '#6A7388')"

  // Optical glass rims
  let d-border = "vars.is_user_custom ? theme.border : (vars.is_light ? '#0F172A22' : '#FFFFFF1A')"
  let d-border-hi = "vars.is_user_custom ? alphaColor(theme.text,.26) : (vars.is_light ? '#0F172A3A' : '#FFFFFF32')"

  // Luxury Accent (Moonlight on dark, Obsidian ink on light, or curated preset / custom accent)
  let d-accent = "theme.mode=='custom' ? theme.accent : vars.is_light ? '#141720' : '#F4F5F8'"
  let d-on-accent = "isLightColor(vars.d_accent) ? '#0B0C0F' : '#FFFFFF'"
  let d-accent-soft = "vars.has_acc ? alphaColor(theme.accent,.16) : (vars.is_light ? '#14172014' : '#F4F5F822')"

  // Semantic accents
  let d-pos = "vars.is_light ? '#0D8049' : '#5CD69C'"
  let d-warn = "vars.is_light ? '#B45309' : '#F2BC57'"
  let d-danger = "vars.is_light ? '#C82828' : '#FF6E6E'"

  // Pills & tactile status beads
  let d-pill-bg = "vars.is_user_custom ? alphaColor(theme.raised,theme.raisedOpacity*.55) : (vars.is_light ? '#FFFFFFA8' : '#FFFFFF0C')"
  let d-pill-hover = "vars.is_user_custom ? alphaColor(lerpColor(theme.raised,theme.text,.10),theme.raisedOpacity*.80) : (vars.is_light ? '#FFFFFFE6' : '#FFFFFF16')"
  let d-pill-border = "vars.is_user_custom ? theme.border : (vars.is_light ? '#0F172A20' : '#FFFFFF16')"
  let d-bead-on = "vars.has_acc ? theme.accent : (vars.is_user_custom ? theme.accent : (vars.is_light ? '#141720' : '#F4F5F8'))"
  let d-bead-off = "vars.is_user_custom ? theme.muted : (vars.is_light ? '#647089' : '#788196')"

  // Quiet settings switches (.nc-switch)
  let d-sw-track-on = "vars.has_acc ? theme.accent : (vars.is_user_custom ? theme.accent : (vars.is_light ? '#141720' : '#F4F5F8'))"
  let d-sw-track-off = "vars.is_light ? '#0F172A1E' : '#0000005C'"
  let d-sw-knob-on = "isLightColor(vars.d_sw_track_on) ? '#0B0C0F' : '#FFFFFF'"
  let d-sw-knob-off = "vars.is_light ? '#FFFFFF' : '#A4ACBE'"

  // HUD Smoked Obsidian / Frosted Porcelain base colors (opaque RGB so backgroundOpacity tints cleanly!)
  let h-surface = "(vars.is_user_custom || (!vars.has_acc && setAlphaColor(theme.surface,1)!=setAlphaColor('#171A20',1) && setAlphaColor(theme.surface,1)!=setAlphaColor('#FFFFFF',1))) ? setAlphaColor(theme.surface,1) : vars.is_light ? '#F1F5FB' : '#0D1019'"
  let h-raised = "vars.is_user_custom ? alphaColor(theme.raised,theme.raisedOpacity*.45) : (vars.is_light ? '#0F172A0F' : '#FFFFFF12')"
  let h-bg = "vars.is_user_custom ? alphaColor(theme.background,.55) : (vars.is_light ? '#0F172A12' : '#00000058')"

  // Unified corner radius across almost all elements driven directly by theme.radius
  let r-win = "clamp(theme.radius,0,16)"
  let r-bar = "clamp(theme.radius,0,16)"
  let r-card = "clamp(theme.radius,0,16)"
  let r-outer = "clamp(theme.radius,0,16)"
  let r-ctrl = "clamp(theme.radius,0,16)"
  let r-pill = "clamp(theme.radius,0,16)"
  let r-sm = "clamp(theme.radius>0 ? max(2,theme.radius-2) : 0,0,14)"
}
