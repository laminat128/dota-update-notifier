#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Отдельное окно для существующей версии «Иврит с нуля».

Не переделывает приложение: просто показывает тот же index.html в WebKit
без панели браузера, адресной строки и вкладок.
"""
import os
import sys

import gi

gi.require_version("Gtk", "3.0")
gi.require_version("WebKit2", "4.1")
from gi.repository import Gtk, WebKit2  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
INDEX = os.path.join(HERE, "index.html")
URL = "file://" + INDEX


def build_window():
    window = Gtk.Window(title="Иврит с нуля")
    window.set_default_size(1120, 780)
    window.set_position(Gtk.WindowPosition.CENTER)
    try:
        window.set_icon_from_file(os.path.join(HERE, "icon.png"))
    except Exception:
        pass

    header = Gtk.HeaderBar()
    header.set_show_close_button(True)
    header.set_title("Иврит с нуля")
    header.set_subtitle("алфавит · чтение · практика · тест")

    reload_btn = Gtk.Button(label="↻ Обновить")
    reload_btn.set_tooltip_text("Перезагрузить приложение")
    reload_btn.connect("clicked", lambda b: view.reload())
    header.pack_start(reload_btn)

    home_btn = Gtk.Button(label="⌂ Обзор")
    home_btn.set_tooltip_text("На главную")
    home_btn.connect("clicked", lambda b: view.load_uri(URL))
    header.pack_start(home_btn)

    window.set_titlebar(header)

    view = WebKit2.WebView()
    settings = view.get_settings()
    settings.set_property("enable-javascript", True)
    settings.set_property("enable-html5-local-storage", True)
    settings.set_property("allow-file-access-from-file-urls", True)
    settings.set_property("allow-universal-access-from-file-urls", True)
    settings.set_property("enable-media", True)
    settings.set_property("enable-webaudio", True)
    settings.set_property("media-playback-allows-inline", True)
    settings.set_property("media-playback-requires-user-gesture", False)

    scroll = Gtk.ScrolledWindow()
    scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.NEVER)
    scroll.add(view)
    window.add(scroll)

    view.connect("load-failed", lambda w, event, uri, error: print("Ошибка загрузки:", uri, error, file=sys.stderr))
    view.load_uri(URL)
    return window, view


def main():
    Gtk.init(sys.argv)
    window, _view = build_window()
    window.connect("destroy", Gtk.main_quit)
    window.show_all()
    Gtk.main()


if __name__ == "__main__":
    main()
