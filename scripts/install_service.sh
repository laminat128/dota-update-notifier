#!/usr/bin/env bash
# Ставит автозапуск Джарвиса через systemd --user.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UNIT_DIR="$HOME/.config/systemd/user"
UNIT="$UNIT_DIR/jarvis.service"

if [ "${1:-}" = "--uninstall" ]; then
  systemctl --user disable --now jarvis 2>/dev/null || true
  rm -f "$UNIT"
  systemctl --user daemon-reload
  echo "Автозапуск удалён."
  exit 0
fi

mkdir -p "$UNIT_DIR"
cat > "$UNIT" <<EOF
[Unit]
Description=Jarvis voice assistant
After=graphical-session.target

[Service]
WorkingDirectory=$ROOT
ExecStart="$ROOT/run.sh"
Restart=on-failure
RestartSec=5

[Install]
WantedBy=default.target
EOF

systemctl --user daemon-reload
systemctl --user enable --now jarvis
echo "Готово. Статус: systemctl --user status jarvis"
