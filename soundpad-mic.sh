#!/usr/bin/env bash
# Подключение виртуального микрофона PWSP (Pipewire Soundpad) к приложениям.
# Звуки саундпада + ваш голос идут в pwsp-virtual-mic, приложения слушают его.
set -euo pipefail
# pactl печатает заголовки на языке системы — парсим их в C-локали
export LC_ALL=C

MIC="pwsp-virtual-mic"

die() { echo "Ошибка: $*" >&2; exit 1; }

mic_id() {
    pactl list short sources | awk -v n="$MIC" '$2 == n {print $1; exit}'
}

real_mic() {
    local name
    name=$(flatpak run ru.arabianq.pwsp cli get input 2>/dev/null \
        | sed -n 's/^true : //p' | sed 's/ - .*$//')
    if [[ -z "$name" ]]; then
        name=$(pactl list short sources \
            | awk '$2 ~ /^alsa_input\./ && $2 !~ /monitor/ {print $2; exit}')
    fi
    echo "$name"
}

# id|source|application.name для всех source-output
outputs() {
    pactl list source-outputs | awk '
        /^Source Output #/ { id=$3; sub("#","",id); app=""; src="" }
        /^[[:space:]]*Source: / { src=$2 }
        /^[[:space:]]*application.name = / { line=$0; sub(/^.*= "/,"",line); sub(/"$/,"",line); app=line }
        /^$/ { if (id != "") { printf "%s|%s|%s\n", id, src, app; id="" } }
        END { if (id != "") printf "%s|%s|%s\n", id, src, app }
    '
}

status() {
    local mid real
    mid=$(mic_id || true)
    real=$(real_mic)
    if [[ -n "$mid" ]]; then
        echo "Виртуальный микрофон: $MIC (source #$mid) — активен"
    else
        echo "Виртуальный микрофон: НЕ НАЙДЕН. Запустите PWSP (Pipewire Soundpad)."
    fi
    echo "Микрофон PWSP (голос): ${real:-не найден}"
    echo
    echo "Приложения, которые слушают микрофон:"
    local id src app mark
    while IFS='|' read -r id src app; do
        [[ -z "$id" ]] && continue
        if [[ "$src" == "$(mic_id 2>/dev/null)" ]]; then
            mark=" hears soundpad"
        else
            mark=" only real mic"
        fi
        printf '  %-28s %-14s source=%s%s\n' "${app:-<unknown>}" "output #$id" "$src" "$mark"
    done < <(outputs)
    echo
    echo "По умолчанию в системе: $(pactl get-default-source)"
}

move_outputs() {
    local target="$1"; shift
    local mid rid id src app
    mid=$(mic_id) || die "Виртуальный микрофон $MIC не найден. Запустите PWSP."
    rid=$(real_mic)
    [[ -n "$rid" ]] || die "Не удалось определить реальный микрофон."

    if [[ $# -eq 0 ]]; then
        set -- ""
    fi

    local found=0
    while IFS='|' read -r id src app; do
        [[ -z "$id" ]] && continue
        local match=0
        for pat in "$@"; do
            [[ -z "$pat" ]] && { match=1; break; }
            if [[ "$pat" == "$id" ]] || [[ "${app,,}" == *"${pat,,}"* ]]; then
                match=1; break
            fi
        done
        [[ $match -eq 1 ]] || continue
        pactl move-source-output "$id" "$target"
        echo "  ${app:-output#$id}: source $src -> $target"
        found=1
    done < <(outputs)
    [[ $found -eq 1 ]] || echo "  Совпадений не найдено. Приложение запущено?"
}

case "${1:-status}" in
    status)
        status
        ;;
    connect)
        shift
        echo "Подключаем к виртуальному микрофону ${MIC}:"
        move_outputs "$MIC" "$@"
        ;;
    restore)
        shift
        rid=$(real_mic)
        echo "Возвращаем на реальный микрофон ${rid}:"
        move_outputs "$rid" "$@"
        ;;
    set-default)
        mid=$(mic_id) || die "Виртуальный микрофон не найден. Запустите PWSP."
        pactl set-default-source "$MIC"
        echo "Теперь $MIC — микрофон по умолчанию."
        ;;
    unset-default)
        rid=$(real_mic)
        pactl set-default-source "$rid"
        echo "Теперь по умолчанию реальный микрофон: $rid"
        ;;
    help|-h|--help)
        cat <<'EOF'
Использование: soundpad-mic.sh [команда] [приложение...]

Команды:
  status                 показать текущие подключения (по умолчанию)
  connect [имя...]       подключить приложения к виртуальному микрофону
                         (без имён — все приложения; имя = подстрока из
                         application.name или номер source-output)
  restore [имя...]       вернуть приложения на реальный микрофон
  set-default            сделать виртуальный микрофон системным по умолчанию
  unset-default          вернуть микрофон по умолчанию на реальный

Примеры:
  ./soundpad-mic.sh connect dota2
  ./soundpad-mic.sh connect
  ./soundpad-mic.sh status
EOF
        ;;
    *)
        die "Неизвестная команда: $1 (см. help)"
        ;;
esac
