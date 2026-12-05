pub mod account_dialogs;
pub mod dialogs;
pub mod home;
pub mod home_landing;
pub mod navigation;
pub mod settings;
pub mod welcome;

use crate::app::{App, Message, Page};
use crate::icons::{SVG_CHECK, SVG_CLOSE, icon_svg};
use crate::theme::TextExt;
use crate::widgets::{vcenter, vertical_hairline};
use iced::alignment::{Horizontal, Vertical};
use iced::widget::{Button, Space, column, container, mouse_area, row, stack, text};
use iced::{Alignment, Background, Border, Element, Length, Padding, mouse, window};

pub fn view_app(app: &App) -> Element<'_, Message> {
    let p = app.palette;
    let radius = app.corner_radius;
    let edge = 6.0;

    let content_shell: Element<'_, Message> = if let Some(ref welcome_state) = app.welcome {
        welcome::view_welcome(app, welcome_state)
    } else {
        let sidebar = navigation::view_sidebar(app);
        let right_canvas: Element<'_, Message> = if app.page == Page::Home {
            let bg = home_landing::view_home_background(app);
            let fg = column![
                navigation::view_canvas_top_bar(app),
                home_landing::view_home_landing(app),
            ]
            .width(Length::Fill)
            .height(Length::Fill);

            container(stack![bg, fg])
                .width(Length::Fill)
                .height(Length::Fill)
                .clip(true)
                .into()
        } else {
            let body: Element<'_, Message> = match app.page {
                Page::Workspace => home::view_home(app),
                Page::Settings => {
                    let edge_pad = if app.is_maximized { 0.0 } else { edge };
                    container(settings::view_settings(app))
                        .width(Length::Fill)
                        .height(Length::Fill)
                        .padding(Padding::new(0.0).right(edge_pad).bottom(edge_pad))
                        .into()
                }
                Page::Home => unreachable!(),
            };
            container(
                column![navigation::view_canvas_top_bar(app), body]
                    .width(Length::Fill)
                    .height(Length::Fill),
            )
            .width(Length::Fill)
            .height(Length::Fill)
            .into()
        };

        row![sidebar, vertical_hairline(p), right_canvas]
            .width(Length::Fill)
            .height(Length::Fill)
            .into()
    };

    let inset = if radius > 0.0 { 1.0 } else { 0.0 };
    let padded_shell = container(content_shell)
        .width(Length::Fill)
        .height(Length::Fill)
        .padding(inset);

    let resize_layer: Element<'_, Message> = if app.is_maximized {
        Space::new().into()
    } else {
        let handle = |w: Length, h: Length, dir: window::Direction| {
            mouse_area(container(Space::new()).width(w).height(h))
                .on_press(Message::ResizeWindow(dir))
        };

        column![
            row![
                handle(Length::Fixed(edge), Length::Fixed(edge), window::Direction::NorthWest),
                handle(Length::Fill, Length::Fixed(edge), window::Direction::North),
                handle(Length::Fixed(edge), Length::Fixed(edge), window::Direction::NorthEast),
            ]
            .width(Length::Fill),
            row![
                handle(Length::Fixed(edge), Length::Fill, window::Direction::West),
                Space::new().width(Length::Fill),
                handle(Length::Fixed(edge), Length::Fill, window::Direction::East),
            ]
            .width(Length::Fill)
            .height(Length::Fill),
            row![
                handle(Length::Fixed(edge), Length::Fixed(edge), window::Direction::SouthWest),
                handle(Length::Fill, Length::Fixed(edge), window::Direction::South),
                handle(Length::Fixed(edge), Length::Fixed(edge), window::Direction::SouthEast),
            ]
            .width(Length::Fill),
        ]
        .width(Length::Fill)
        .height(Length::Fill)
        .into()
    };

    let account_popover_layer: Element<'_, Message> = if app.account_popover_open {
        account_dialogs::view_account_popover(app)
    } else {
        Space::new().into()
    };

    let servers_popover_layer: Element<'_, Message> =
        if app.servers_popover_open && app.welcome.is_none() {
            home::view_servers_popover(app)
        } else {
            Space::new().into()
        };

    let ms_login_layer: Element<'_, Message> = if app.ms_login_busy {
        account_dialogs::view_microsoft_login_modal(app)
    } else {
        Space::new().into()
    };

    let modal_layer: Element<'_, Message> = if let Some(ref modal) = app.modal {
        dialogs::view_modal(app, modal)
    } else {
        Space::new().into()
    };

    let drop_layer: Element<'_, Message> = if app.dragging_files {
        container(
            container(
                text(app.tr("content.empty.hint"))
                    .size(13)
                    .medium()
                    .shaped()
                    .color(p.text_primary),
            )
            .padding([14, 20])
            .style(p.dialog_panel_style()),
        )
        .width(Length::Fill)
        .height(Length::Fill)
        .align_x(Horizontal::Center)
        .align_y(Vertical::Center)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.scrim)),
            border: Border {
                radius: radius.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .into()
    } else {
        Space::new().into()
    };

    let toast_layer: Element<'_, Message> = if let Some(ref toast) = app.toast {
        let (ic, ic_col) = if toast.is_error {
            (SVG_CLOSE, p.accent_red)
        } else {
            (SVG_CHECK, p.accent_green)
        };
        let pill = mouse_area(
            container(
                row![
                    icon_svg(ic, 14.0, ic_col),
                    text(&toast.message)
                        .size(12.5)
                        .shaped()
                        .color(p.text_primary),
                    Button::new(vcenter(icon_svg(SVG_CLOSE, 12.0, p.text_muted)))
                        .on_press(Message::DismissToast)
                        .style(p.ghost_button(5.0))
                        .height(Length::Fixed(22.0))
                        .padding([0, 4]),
                ]
                .spacing(10)
                .align_y(Alignment::Center),
            )
            .max_width(480.0)
            .padding([8, 12])
            .style(p.toast_panel_style()),
        )
        .interaction(mouse::Interaction::Idle)
        .on_press(Message::NoOp)
        .on_right_press(Message::NoOp)
        .on_middle_press(Message::NoOp)
        .on_scroll(|_| Message::NoOp);

        let on_home_canvas = app.welcome.is_none() && app.page == Page::Home;
        if on_home_canvas {
            container(
                column![
                    row![Space::new().width(Length::Fill), pill],
                    Space::new().height(Length::Fill),
                ]
                .width(Length::Fill)
                .height(Length::Fill),
            )
            .width(Length::Fill)
            .height(Length::Fill)
            .padding(Padding::new(0.0).top(52.0).right(20.0))
            .into()
        } else {
            let bottom_pad = if app.welcome.is_some() { 64.0 } else { 16.0 };
            container(
                column![
                    Space::new().height(Length::Fill),
                    row![Space::new().width(Length::Fill), pill],
                ]
                .width(Length::Fill)
                .height(Length::Fill),
            )
            .width(Length::Fill)
            .height(Length::Fill)
            .padding(Padding::new(16.0).bottom(bottom_pad))
            .into()
        }
    } else {
        Space::new().into()
    };

    container(stack![
        padded_shell,
        resize_layer,
        account_popover_layer,
        servers_popover_layer,
        ms_login_layer,
        modal_layer,
        drop_layer,
        toast_layer,
    ])
    .width(Length::Fill)
    .height(Length::Fill)
    .clip(true)
    .style(p.root_window_style(radius))
    .into()
}
