use crate::app::{App, Message};
use crate::icons::{
    SVG_ALERT, SVG_CHEVRON_DOWN, SVG_CLOCK, SVG_CLOSE, SVG_EXTERNAL, SVG_MODRINTH, SVG_NIGHTCLIENT,
    SVG_PAUSE, SVG_PLAY, SVG_PLUS, SVG_SLIDERS, SVG_STOP, SVG_VANILLA, icon_svg, loader_icon_svg,
};
use crate::theme::{TextExt, truncate_ellipsis};
use crate::video_bg::{HomeVideoProgram, is_wgpu_video_active};
use crate::widgets::vcenter;
use iced::alignment::{Horizontal, Vertical};
use iced::gradient;
use iced::widget::{Button, Row, Space, button, column, container, image, row, shader, stack, text};
use iced::{Alignment, Background, Border, Color, ContentFit, Element, Length, Padding, Shadow, Theme, Vector};
use nl_core::{CrashDiagnosis, CrashKind, InstanceRecord, InstanceStatus, LoaderKind};
use nl_night::VisualsCompatibility;

const GLASS_BG: Color = Color::from_rgba(0.052, 0.058, 0.076, 0.76);
const GLASS_BORDER: Color = Color::from_rgba(1.0, 1.0, 1.0, 0.11);
const GLASS_BTN_BG: Color = Color::from_rgba(1.0, 1.0, 1.0, 0.08);
const GLASS_BTN_HOVER: Color = Color::from_rgba(1.0, 1.0, 1.0, 0.15);
const GLASS_BTN_PRESS: Color = Color::from_rgba(1.0, 1.0, 1.0, 0.05);
const GLASS_TEXT_PRIMARY: Color = Color::from_rgb(0.955, 0.960, 0.975);
const GLASS_TEXT_SECONDARY: Color = Color::from_rgba(0.84, 0.87, 0.93, 0.82);
const GLASS_TEXT_MUTED: Color = Color::from_rgba(0.75, 0.79, 0.87, 0.64);
const GLASS_CTA_BG: Color = Color::from_rgb(0.96, 0.965, 0.98);
const GLASS_CTA_HOVER: Color = Color::WHITE;
const GLASS_CTA_PRESS: Color = Color::from_rgb(0.86, 0.87, 0.90);
const GLASS_CTA_TEXT: Color = Color::from_rgb(0.06, 0.07, 0.09);

pub fn view_home_background(app: &App) -> Element<'_, Message> {
    let inner_radius = (app.corner_radius - 1.0).max(0.0);
    let right_radius = iced::border::Radius::new(0.0)
        .top_right(inner_radius)
        .bottom_right(inner_radius);
    let wgpu_active = is_wgpu_video_active();
    let has_frame = app.home_video.has_frame();

    if app.config.home_animated_background && wgpu_active && has_frame {
        return shader(HomeVideoProgram {
            source: app.home_video.source(),
            animating: app.should_animate_home_bg(),
            corner_radius: inner_radius,
            bottom_scrim: 0.74,
            top_scrim: 0.30,
        })
        .width(Length::Fill)
        .height(Length::Fill)
        .into();
    }

    let poster = image(app.home_poster_handle.clone())
        .content_fit(ContentFit::Cover)
        .border_radius(right_radius)
        .width(Length::Fill)
        .height(Length::Fill);

    let top_scrim = container(Space::new().width(Length::Fill).height(Length::Fixed(64.0)))
        .width(Length::Fill)
        .height(Length::Fixed(64.0))
        .style(move |_| {
            let grad = gradient::Linear::new(std::f32::consts::PI)
                .add_stop(0.0, Color::from_rgba(0.0, 0.0, 0.0, 0.32))
                .add_stop(1.0, Color::TRANSPARENT);
            container::Style {
                background: Some(Background::Gradient(grad.into())),
                border: Border {
                    radius: iced::border::Radius::new(0.0).top_right(inner_radius),
                    ..Default::default()
                },
                ..Default::default()
            }
        });

    let bottom_scrim = container(Space::new().width(Length::Fill).height(Length::Fixed(240.0)))
        .width(Length::Fill)
        .height(Length::Fixed(240.0))
        .style(move |_| {
            let grad = gradient::Linear::new(std::f32::consts::PI)
                .add_stop(0.0, Color::TRANSPARENT)
                .add_stop(1.0, Color::from_rgba(0.0, 0.0, 0.0, 0.74));
            container::Style {
                background: Some(Background::Gradient(grad.into())),
                border: Border {
                    radius: iced::border::Radius::new(0.0).bottom_right(inner_radius),
                    ..Default::default()
                },
                ..Default::default()
            }
        });

    let scrim_overlay = column![top_scrim, Space::new().height(Length::Fill), bottom_scrim]
        .width(Length::Fill)
        .height(Length::Fill);

    if app.config.home_animated_background && (has_frame || wgpu_active) {
        let video_layer = shader(HomeVideoProgram {
            source: app.home_video.source(),
            animating: app.should_animate_home_bg(),
            corner_radius: inner_radius,
            bottom_scrim: 0.74,
            top_scrim: 0.30,
        })
        .width(Length::Fill)
        .height(Length::Fill);

        return stack![poster, scrim_overlay, video_layer]
            .width(Length::Fill)
            .height(Length::Fill)
            .into();
    }

    stack![poster, scrim_overlay]
        .width(Length::Fill)
        .height(Length::Fill)
        .into()
}

pub fn view_home_landing(app: &App) -> Element<'_, Message> {
    let is_compact = app.is_compact();
    let active_inst = app.selected_instance().or_else(|| app.instances.first());

    let mut bottom_stack = column![].spacing(8).width(Length::Fill);

    if let Some(inst) = active_inst
        && let Some(InstanceStatus::Crashed {
            exit_code,
            diagnosis,
        }) = app.statuses.get(&inst.config.id)
    {
        bottom_stack = bottom_stack.push(view_home_crash_banner(
            app,
            &inst.config.id,
            *exit_code,
            diagnosis,
        ));
    }

    if app.instances.len() > 1 {
        bottom_stack = bottom_stack.push(view_recent_pills(app, active_inst, is_compact));
    }

    let dock: Element<'_, Message> = if let Some(inst) = active_inst {
        view_instance_dock(app, inst, is_compact)
    } else {
        view_empty_dock(app)
    };
    bottom_stack = bottom_stack.push(dock);

    let pad_x = if is_compact { 16.0 } else { 24.0 };
    container(
        column![Space::new().height(Length::Fill), bottom_stack]
            .width(Length::Fill)
            .height(Length::Fill),
    )
    .width(Length::Fill)
    .height(Length::Fill)
    .padding(Padding::new(0.0).left(pad_x).right(pad_x).bottom(20.0))
    .into()
}

fn view_recent_pills<'a>(
    app: &'a App,
    active_inst: Option<&'a InstanceRecord>,
    is_compact: bool,
) -> Element<'a, Message> {
    let p = app.palette;
    let active_id = active_inst.map(|i| i.config.id.as_str());
    let max_pills = if is_compact { 3 } else { 4 };
    let name_budget = if is_compact { 14 } else { 18 };

    let mut pills = Row::new().spacing(6).align_y(Alignment::Center);
    for inst in app.instances.iter().take(max_pills) {
        let selected = active_id == Some(inst.config.id.as_str());
        let crashed = matches!(
            app.statuses.get(&inst.config.id),
            Some(InstanceStatus::Crashed { .. })
        );
        let label = truncate_ellipsis(&inst.config.name, name_budget);
        let ic_col = if crashed {
            p.accent_red
        } else if selected {
            GLASS_TEXT_PRIMARY
        } else {
            GLASS_TEXT_MUTED
        };
        let txt_col = if selected {
            GLASS_TEXT_PRIMARY
        } else {
            GLASS_TEXT_SECONDARY
        };
        pills = pills.push(
            Button::new(vcenter(
                row![
                    icon_svg(loader_icon_svg(inst.config.loader), 12.0, ic_col),
                    text(label).size(11.5).medium().nowrap().color(txt_col),
                ]
                .spacing(6)
                .align_y(Alignment::Center),
            ))
            .on_press(Message::SelectHomeInstance(inst.config.id.clone()))
            .style(glass_pill_button(selected))
            .height(Length::Fixed(28.0))
            .padding(Padding::new(0.0).left(10.0).right(11.0)),
        );
    }

    row![pills, Space::new().width(Length::Fill)]
        .align_y(Alignment::Center)
        .width(Length::Fill)
        .into()
}

fn view_instance_dock<'a>(
    app: &'a App,
    inst: &'a InstanceRecord,
    is_compact: bool,
) -> Element<'a, Message> {
    let p = app.palette;
    let status = app.statuses.get(&inst.config.id);
    let nc_armed = inst.config.nightclient_enabled
        && app.visuals_compat_for(inst) == VisualsCompatibility::Ready;

    let emblem = container(icon_svg(
        loader_icon_svg(inst.config.loader),
        19.0,
        GLASS_TEXT_PRIMARY,
    ))
    .width(40)
    .height(40)
    .align_x(Horizontal::Center)
    .align_y(Vertical::Center)
    .style(|_| container::Style {
        background: Some(Background::Color(Color::from_rgba(1.0, 1.0, 1.0, 0.08))),
        border: Border {
            color: Color::from_rgba(1.0, 1.0, 1.0, 0.12),
            width: 1.0,
            radius: 10.0.into(),
        },
        ..Default::default()
    });

    let name_display = truncate_ellipsis(&inst.config.name, if is_compact { 18 } else { 32 });

    let loader_label = if !is_compact
        && inst.config.loader != LoaderKind::Vanilla
        && let Some(ref lv) = inst.config.loader_version
    {
        format!("{} {lv}", inst.config.loader.display_name())
    } else {
        inst.config.loader.display_name().to_string()
    };

    let mut meta = row![
        row![
            icon_svg(SVG_VANILLA, 11.5, GLASS_TEXT_MUTED),
            text(inst.config.mc_version.clone())
                .size(11.5)
                .nowrap()
                .color(GLASS_TEXT_SECONDARY),
        ]
        .spacing(4)
        .align_y(Alignment::Center),
        row![
            icon_svg(loader_icon_svg(inst.config.loader), 11.5, GLASS_TEXT_MUTED),
            text(loader_label)
                .size(11.5)
                .nowrap()
                .color(GLASS_TEXT_SECONDARY),
        ]
        .spacing(4)
        .align_y(Alignment::Center),
    ]
    .spacing(12)
    .align_y(Alignment::Center);

    if nc_armed {
        meta = meta.push(
            row![
                icon_svg(SVG_NIGHTCLIENT, 11.5, p.accent_green),
                text("NightClient")
                    .size(11.5)
                    .medium()
                    .nowrap()
                    .color(p.accent_green),
            ]
            .spacing(4)
            .align_y(Alignment::Center),
        );
    }

    match status {
        Some(InstanceStatus::Preparing { stage, progress }) => {
            let pct = (progress.clamp(0.0, 1.0) * 100.0).round() as u32;
            meta = meta.push(
                text(format!("· {} {pct}%", app.i18n.stage_label(stage)))
                    .size(11.5)
                    .mono_medium()
                    .nowrap()
                    .color(GLASS_TEXT_PRIMARY),
            );
        }
        Some(InstanceStatus::Crashed { diagnosis, .. }) => {
            let (crash_title, _) = app.i18n.crash_copy(&diagnosis.kind);
            meta = meta.push(
                row![
                    icon_svg(SVG_ALERT, 11.5, p.accent_red),
                    text(crash_title)
                        .size(11.5)
                        .medium()
                        .nowrap()
                        .color(p.accent_red),
                ]
                .spacing(4)
                .align_y(Alignment::Center),
            );
        }
        _ => {}
    }

    let info_col = container(
        column![
            text(name_display)
                .size(16.5)
                .medium()
                .nowrap()
                .color(GLASS_TEXT_PRIMARY),
            meta,
        ]
        .spacing(2)
        .width(Length::Fill),
    )
    .width(Length::Fill)
    .clip(true);

    let mut actions = Row::new().spacing(8).align_y(Alignment::Center);

    if app.config.home_animated_background && is_wgpu_video_active() && app.home_video.has_frame() {
        let pause_ic = if app.home_bg_paused {
            SVG_PLAY
        } else {
            SVG_PAUSE
        };
        let pause_btn = Button::new(
            container(icon_svg(pause_ic, 13.0, GLASS_TEXT_SECONDARY))
                .width(Length::Fill)
                .height(Length::Fill)
                .align_x(Horizontal::Center)
                .align_y(Vertical::Center),
        )
        .on_press(Message::ToggleHomeBgPaused)
        .style(glass_icon_button())
        .width(Length::Fixed(38.0))
        .height(Length::Fixed(38.0))
        .padding(0);
        actions = actions.push(pause_btn);
    }

    let manage_btn = Button::new(
        container(icon_svg(SVG_SLIDERS, 14.5, GLASS_TEXT_SECONDARY))
            .width(Length::Fill)
            .height(Length::Fill)
            .align_x(Horizontal::Center)
            .align_y(Vertical::Center),
    )
    .on_press(Message::SelectInstance(inst.config.id.clone()))
    .style(glass_icon_button())
    .width(Length::Fixed(38.0))
    .height(Length::Fixed(38.0))
    .padding(0);
    actions = actions.push(manage_btn);

    actions = actions.push(view_dock_play_button(app, inst));

    container(
        row![emblem, info_col, actions]
            .spacing(13)
            .align_y(Alignment::Center)
            .width(Length::Fill),
    )
    .width(Length::Fill)
    .padding(Padding::new(12.0).left(14.0).right(14.0))
    .style(glass_dock_style)
    .into()
}

fn view_dock_play_button<'a>(app: &'a App, inst: &'a InstanceRecord) -> Element<'a, Message> {
    let p = app.palette;
    let status = app.statuses.get(&inst.config.id);
    match status {
        Some(InstanceStatus::Preparing { .. }) => Button::new(vcenter(
            text(app.tr("header.preparing"))
                .size(12.5)
                .mono_medium()
                .nowrap()
                .color(GLASS_TEXT_PRIMARY),
        ))
        .on_press(Message::CancelPrepare(inst.config.id.clone()))
        .style(glass_icon_button())
        .height(Length::Fixed(38.0))
        .padding(Padding::new(0.0).left(16.0).right(16.0))
        .into(),
        Some(InstanceStatus::Running { .. }) => {
            let elapsed_str = app
                .elapsed_secs(&inst.config.id)
                .map(|s| app.i18n.format_elapsed(s));
            let mut inner = row![
                icon_svg(SVG_STOP, 11.0, p.accent_red),
                text(app.tr("header.stop"))
                    .size(12.5)
                    .medium()
                    .nowrap()
                    .color(GLASS_TEXT_PRIMARY),
            ]
            .spacing(7)
            .align_y(Alignment::Center);
            if let Some(elapsed) = elapsed_str {
                inner = inner.push(
                    row![
                        icon_svg(SVG_CLOCK, 11.5, p.accent_green),
                        text(elapsed)
                            .size(11.5)
                            .mono_medium()
                            .nowrap()
                            .color(p.accent_green),
                    ]
                    .spacing(4)
                    .align_y(Alignment::Center),
                );
            }
            Button::new(vcenter(inner))
                .on_press(Message::StopInstance {
                    id: inst.config.id.clone(),
                    force: false,
                })
                .style(glass_icon_button())
                .height(Length::Fixed(38.0))
                .padding(Padding::new(0.0).left(14.0).right(15.0))
                .into()
        }
        Some(InstanceStatus::Stopping) => Button::new(vcenter(
            row![
                icon_svg(SVG_STOP, 11.0, p.accent_orange),
                text(app.tr("header.force_kill"))
                    .size(12.5)
                    .medium()
                    .nowrap()
                    .color(GLASS_TEXT_PRIMARY),
            ]
            .spacing(8)
            .align_y(Alignment::Center),
        ))
        .on_press(Message::StopInstance {
            id: inst.config.id.clone(),
            force: true,
        })
        .style(glass_icon_button())
        .height(Length::Fixed(38.0))
        .padding(Padding::new(0.0).left(14.0).right(16.0))
        .into(),
        Some(InstanceStatus::Crashed { .. }) | Some(InstanceStatus::Idle) | None => {
            let play_main = Button::new(vcenter(
                row![
                    icon_svg(SVG_PLAY, 12.0, GLASS_CTA_TEXT),
                    text(app.tr("header.play"))
                        .size(13.5)
                        .medium()
                        .nowrap()
                        .color(GLASS_CTA_TEXT),
                ]
                .spacing(8)
                .align_y(Alignment::Center),
            ))
            .on_press(Message::LaunchInstance {
                id: inst.config.id.clone(),
                quick_play: None,
            })
            .style(glass_cta_split_left())
            .height(Length::Fixed(38.0))
            .padding(Padding::new(0.0).left(18.0).right(15.0));

            let split_sep = container(Space::new())
                .width(Length::Fixed(1.0))
                .height(Length::Fixed(38.0))
                .style(|_| container::Style {
                    background: Some(Background::Color(Color {
                        a: 0.20,
                        ..GLASS_CTA_TEXT
                    })),
                    ..Default::default()
                });

            let servers_toggle = Button::new(
                container(icon_svg(SVG_CHEVRON_DOWN, 13.5, GLASS_CTA_TEXT))
                    .width(Length::Fill)
                    .height(Length::Fill)
                    .align_x(Horizontal::Center)
                    .align_y(Vertical::Center),
            )
            .on_press(Message::ToggleServersPopover)
            .style(glass_cta_split_right(app.servers_popover_open))
            .width(Length::Fixed(32.0))
            .height(Length::Fixed(38.0))
            .padding(0);

            row![play_main, split_sep, servers_toggle]
                .spacing(0)
                .align_y(Alignment::Center)
                .into()
        }
    }
}

fn view_empty_dock(app: &App) -> Element<'_, Message> {
    let emblem = container(icon_svg(SVG_NIGHTCLIENT, 20.0, GLASS_TEXT_PRIMARY))
        .width(40)
        .height(40)
        .align_x(Horizontal::Center)
        .align_y(Vertical::Center)
        .style(|_| container::Style {
            background: Some(Background::Color(Color::from_rgba(1.0, 1.0, 1.0, 0.08))),
            border: Border {
                color: Color::from_rgba(1.0, 1.0, 1.0, 0.12),
                width: 1.0,
                radius: 10.0.into(),
            },
            ..Default::default()
        });

    let info_col = container(
        column![
            text(app.tr("home.welcome_title"))
                .size(16.5)
                .medium()
                .shaped()
                .width(Length::Fill)
                .color(GLASS_TEXT_PRIMARY),
            text(app.tr("empty.subtitle"))
                .size(12)
                .shaped()
                .width(Length::Fill)
                .color(GLASS_TEXT_SECONDARY),
        ]
        .spacing(2)
        .width(Length::Fill),
    )
    .width(Length::Fill)
    .clip(true);

    let import_btn = Button::new(vcenter(
        row![
            icon_svg(SVG_MODRINTH, 13.0, GLASS_TEXT_SECONDARY),
            text(app.tr("empty.import_mrpack"))
                .size(12.5)
                .medium()
                .nowrap()
                .color(GLASS_TEXT_PRIMARY),
        ]
        .spacing(6)
        .align_y(Alignment::Center),
    ))
    .on_press(Message::ImportMrpackPick)
    .style(glass_icon_button())
    .height(Length::Fixed(36.0))
    .padding(Padding::new(0.0).left(12.0).right(13.0));

    let create_btn = Button::new(vcenter(
        row![
            icon_svg(SVG_PLUS, 13.5, GLASS_CTA_TEXT),
            text(app.tr("empty.new_instance"))
                .size(12.5)
                .medium()
                .nowrap()
                .color(GLASS_CTA_TEXT),
        ]
        .spacing(6)
        .align_y(Alignment::Center),
    ))
    .on_press(Message::OpenCreateModal)
    .style(glass_cta_button())
    .height(Length::Fixed(36.0))
    .padding(Padding::new(0.0).left(14.0).right(16.0));

    container(
        row![emblem, info_col, import_btn, create_btn]
            .spacing(10)
            .align_y(Alignment::Center)
            .width(Length::Fill),
    )
    .width(Length::Fill)
    .padding(Padding::new(12.0).left(14.0).right(14.0))
    .style(glass_dock_style)
    .into()
}

fn view_home_crash_banner<'a>(
    app: &'a App,
    instance_id: &'a str,
    exit_code: Option<i32>,
    diag: &'a CrashDiagnosis,
) -> Element<'a, Message> {
    let p = app.palette;
    let (title, summary) = app.i18n.crash_copy(&diag.kind);
    let title_display = match exit_code {
        Some(code) if !matches!(diag.kind, CrashKind::Unknown { .. }) => {
            format!("{title} ({code})")
        }
        _ => title,
    };

    let close_btn = Button::new(
        container(icon_svg(SVG_CLOSE, 12.5, GLASS_TEXT_MUTED))
            .width(Length::Fill)
            .height(Length::Fill)
            .align_x(Horizontal::Center)
            .align_y(Vertical::Center),
    )
    .on_press(Message::DismissCrash(instance_id.to_string()))
    .style(glass_icon_button())
    .width(Length::Fixed(26.0))
    .height(Length::Fixed(26.0))
    .padding(0);

    let mut action_btns = Row::new().spacing(8).align_y(Alignment::Center);
    if let Some(ref fix) = diag.fix_action {
        action_btns = action_btns.push(
            Button::new(vcenter(
                text(app.i18n.crash_fix_label(fix))
                    .size(11.5)
                    .medium()
                    .nowrap()
                    .color(GLASS_CTA_TEXT),
            ))
            .on_press(Message::ApplyCrashFix(instance_id.to_string(), fix.clone()))
            .style(glass_cta_button())
            .height(Length::Fixed(28.0))
            .padding([0, 11]),
        );
    }
    action_btns = action_btns.push(
        Button::new(vcenter(
            row![
                icon_svg(SVG_EXTERNAL, 11.5, GLASS_TEXT_SECONDARY),
                text(app.tr("crash.upload_logs"))
                    .size(11.5)
                    .medium()
                    .nowrap()
                    .color(GLASS_TEXT_PRIMARY),
            ]
            .spacing(5)
            .align_y(Alignment::Center),
        ))
        .on_press(Message::UploadCrashLog(instance_id.to_string()))
        .style(glass_icon_button())
        .height(Length::Fixed(28.0))
        .padding([0, 10]),
    );

    let header_row = row![
        icon_svg(SVG_ALERT, 16.0, p.accent_red),
        container(
            column![
                text(title_display)
                    .size(13)
                    .medium()
                    .shaped()
                    .width(Length::Fill)
                    .color(GLASS_TEXT_PRIMARY),
                text(summary)
                    .size(11.5)
                    .shaped()
                    .width(Length::Fill)
                    .color(GLASS_TEXT_SECONDARY),
            ]
            .spacing(2)
            .width(Length::Fill),
        )
        .width(Length::Fill)
        .clip(true),
        close_btn,
    ]
    .spacing(10)
    .align_y(Alignment::Center)
    .width(Length::Fill);

    let actions_row = container(
        action_btns
            .wrap()
            .vertical_spacing(6)
            .align_x(Horizontal::Left),
    )
    .width(Length::Fill)
    .padding(Padding::new(0.0).left(26.0));

    let accent_red = p.accent_red;
    container(column![header_row, actions_row].spacing(8).width(Length::Fill))
        .width(Length::Fill)
        .padding(Padding::new(11.0).left(14.0).right(14.0))
        .style(move |_| container::Style {
            background: Some(Background::Color(GLASS_BG)),
            border: Border {
                color: Color {
                    a: 0.48,
                    ..accent_red
                },
                width: 1.0,
                radius: 12.0.into(),
            },
            shadow: Shadow {
                color: Color::from_rgba(0.0, 0.0, 0.0, 0.42),
                offset: Vector::new(0.0, 8.0),
                blur_radius: 22.0,
            },
            text_color: Some(GLASS_TEXT_PRIMARY),
            ..Default::default()
        })
        .into()
}

fn glass_dock_style(_theme: &Theme) -> container::Style {
    container::Style {
        background: Some(Background::Color(GLASS_BG)),
        border: Border {
            color: GLASS_BORDER,
            width: 1.0,
            radius: 14.0.into(),
        },
        shadow: Shadow {
            color: Color::from_rgba(0.0, 0.0, 0.0, 0.48),
            offset: Vector::new(0.0, 10.0),
            blur_radius: 28.0,
        },
        text_color: Some(GLASS_TEXT_PRIMARY),
        ..Default::default()
    }
}

fn glass_pill_button(selected: bool) -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let bg = if selected {
            match status {
                button::Status::Hovered => Color::from_rgba(0.11, 0.12, 0.16, 0.84),
                _ => Color::from_rgba(0.075, 0.082, 0.110, 0.78),
            }
        } else {
            match status {
                button::Status::Hovered => Color::from_rgba(0.075, 0.082, 0.110, 0.72),
                button::Status::Pressed => Color::from_rgba(0.045, 0.050, 0.068, 0.76),
                _ => Color::from_rgba(0.045, 0.050, 0.068, 0.58),
            }
        };
        let border_col = if selected {
            Color::from_rgba(1.0, 1.0, 1.0, 0.24)
        } else {
            Color::from_rgba(1.0, 1.0, 1.0, 0.09)
        };
        button::Style {
            background: Some(Background::Color(bg)),
            text_color: GLASS_TEXT_PRIMARY,
            border: Border {
                color: border_col,
                width: 1.0,
                radius: 8.0.into(),
            },
            ..Default::default()
        }
    }
}

fn glass_icon_button() -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let bg = match status {
            button::Status::Hovered => GLASS_BTN_HOVER,
            button::Status::Pressed => GLASS_BTN_PRESS,
            _ => GLASS_BTN_BG,
        };
        button::Style {
            background: Some(Background::Color(bg)),
            text_color: GLASS_TEXT_PRIMARY,
            border: Border {
                color: Color::from_rgba(1.0, 1.0, 1.0, 0.12),
                width: 1.0,
                radius: 9.0.into(),
            },
            ..Default::default()
        }
    }
}

fn glass_cta_button() -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let bg = match status {
            button::Status::Hovered => GLASS_CTA_HOVER,
            button::Status::Pressed => GLASS_CTA_PRESS,
            _ => GLASS_CTA_BG,
        };
        button::Style {
            background: Some(Background::Color(bg)),
            text_color: GLASS_CTA_TEXT,
            border: Border {
                color: Color::TRANSPARENT,
                width: 0.0,
                radius: 9.0.into(),
            },
            ..Default::default()
        }
    }
}

fn glass_cta_split_left() -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let bg = match status {
            button::Status::Hovered => GLASS_CTA_HOVER,
            button::Status::Pressed => GLASS_CTA_PRESS,
            _ => GLASS_CTA_BG,
        };
        button::Style {
            background: Some(Background::Color(bg)),
            text_color: GLASS_CTA_TEXT,
            border: Border {
                color: Color::TRANSPARENT,
                width: 0.0,
                radius: iced::border::Radius::new(0.0).top_left(9.0).bottom_left(9.0),
            },
            ..Default::default()
        }
    }
}

fn glass_cta_split_right(open: bool) -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let bg = match status {
            button::Status::Hovered => GLASS_CTA_HOVER,
            button::Status::Pressed => GLASS_CTA_PRESS,
            _ if open => GLASS_CTA_HOVER,
            _ => GLASS_CTA_BG,
        };
        button::Style {
            background: Some(Background::Color(bg)),
            text_color: GLASS_CTA_TEXT,
            border: Border {
                color: Color::TRANSPARENT,
                width: 0.0,
                radius: iced::border::Radius::new(0.0)
                    .top_right(9.0)
                    .bottom_right(9.0),
            },
            ..Default::default()
        }
    }
}
