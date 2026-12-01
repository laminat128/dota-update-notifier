#!/usr/bin/env bash
# =============================================================================
#  wireguard-vps-setup.sh
#
#  Одна команда: поднять свой WireGuard VPN-сервер на чистом Ubuntu 22.04/24.04
#  VPS за границей + выдать готовый конфиг + QR для Android-приложения WireGuard.
#
#  ВАЖНО (честно):
#   - Скрипт НИКТО не запускал в твоей среде, результат НЕ проверялся. Нужен
#     реальный VPS с публичным IPv4 и root, где Telegram НЕ заблокирован.
#   - Выход в интернет будет из страны твоего VPS, а не отсюда. Если Telegram
#     заблокирован и там, смысла нет.
#   - Обычный WireGuard по UDP могут резать DPI (например, в РФ). Если не
#     заработает Telegram, пробуй AmneziaWG (приложение Amnezia VPN) или
#     Xray/VLESS-Reality по TCP 443. Этот скрипт проверяет ТОЛЬКО WireGuard.
#   - Открой входящий UDP-порт ${SERVER_PORT:-51820} и в фаерволе VPS (ufw),
#     и в панели провайдера (security group / cloud firewall).
#
#  Запуск на сервере (НЕ на этом ПК):
#     sudo bash wireguard-vps-setup.sh
#     # параметры: SERVER_PORT=443 sudo -E bash wireguard-vps-setup.sh
#
#  Использование на Android после запуска см. ANDROID.md рядом.
# =============================================================================
set -euo pipefail

SERVER_PORT="${SERVER_PORT:-51820}"
WG_IFACE="wg0"
VPN_SUBNET="10.7.0.0/24"
SERVER_VPN_IP="10.7.0.1"
CLIENT_VPN_IP="10.7.0.2"
CLIENT_DNS="1.1.1.1, 1.0.0.1"
OUT_CONF="/root/wireguard-android.conf"

if [[ "${EUID}" -ne 0 ]]; then
  echo "Запусти от root: sudo bash $0" >&2
  exit 1
fi

echo "==> [1/6] Устанавливаю wireguard, qrencode, iptables..."
export DEBIAN_FRONTEND=noninteractive
apt-get update -y
apt-get install -y wireguard qrencode iptables curl ca-certificates

echo "==> [2/6] Включаю IPv4 forwarding..."
sysctl -w net.ipv4.ip_forward=1
if ! grep -qE '^[[:space:]]*net\.ipv4\.ip_forward[[:space:]]*=[[:space:]]*1' /etc/sysctl.conf; then
  echo 'net.ipv4.ip_forward=1' >> /etc/sysctl.conf
fi
# Снижаем риск утечки IPv6 мимо VPN на уровне сервера (IPv6 не натим).
sysctl -w net.ipv6.conf.all.forwarding=0 || true

PUB_IFACE="$(ip -4 route show default | awk '{print $5; exit}')"
PUB_IFACE="${PUB_IFACE:-eth0}"
PUB_IP="$(curl -s --max-time 5 https://ifconfig.me || true)"
if [[ -z "${PUB_IP}" ]]; then
  PUB_IP="$(ip -4 addr show "${PUB_IFACE}" | awk '/inet /{print $2; exit}' | cut -d/ -f1)"
fi
echo "    внешний интерфейс: ${PUB_IFACE}, endpoint: ${PUB_IP}:${SERVER_PORT}"

echo "==> [3/6] Генерирую ключи (WireGuard, Curve25519)..."
umask 077
SERVER_PRIV="$(wg genkey)"
SERVER_PUB="$(printf '%s' "${SERVER_PRIV}" | wg pubkey)"
CLIENT_PRIV="$(wg genkey)"
CLIENT_PUB="$(printf '%s' "${CLIENT_PRIV}" | wg pubkey)"
PSK="$(wg genpsk)"

echo "==> [4/6] Пишу /etc/wireguard/${WG_IFACE}.conf..."
mkdir -p /etc/wireguard
cat > "/etc/wireguard/${WG_IFACE}.conf" <<EOF
[Interface]
Address = ${SERVER_VPN_IP}/24
ListenPort = ${SERVER_PORT}
PrivateKey = ${SERVER_PRIV}

PostUp   = iptables -A FORWARD -i %i -j ACCEPT; iptables -A FORWARD -o %i -j ACCEPT; iptables -t nat -A POSTROUTING -o ${PUB_IFACE} -j MASQUERADE
PostDown = iptables -D FORWARD -i %i -j ACCEPT; iptables -D FORWARD -o %i -j ACCEPT; iptables -t nat -D POSTROUTING -o ${PUB_IFACE} -j MASQUERADE

[Peer]
PublicKey = ${CLIENT_PUB}
PresharedKey = ${PSK}
AllowedIPs = ${CLIENT_VPN_IP}/32
EOF
chmod 600 "/etc/wireguard/${WG_IFACE}.conf"

echo "==> [5/6] Пишу клиентский конфиг для Android: ${OUT_CONF}"
cat > "${OUT_CONF}" <<EOF
[Interface]
PrivateKey = ${CLIENT_PRIV}
Address = ${CLIENT_VPN_IP}/24
DNS = ${CLIENT_DNS}

[Peer]
PublicKey = ${SERVER_PUB}
PresharedKey = ${PSK}
Endpoint = ${PUB_IP}:${SERVER_PORT}
AllowedIPs = 0.0.0.0/0
PersistentKeepalive = 25
EOF
chmod 600 "${OUT_CONF}"

echo "==> [6/6] Включаю и запускаю wg-quick@${WG_IFACE}..."
if command -v ufw >/dev/null 2>&1 && ufw status | grep -qi active; then
  ufw allow "${SERVER_PORT}/udp" || true
fi
systemctl enable "wg-quick@${WG_IFACE}"
systemctl restart "wg-quick@${WG_IFACE}"

echo
echo "================ ГОТОВО ================"
echo "Статус:  wg show ${WG_IFACE}"
echo "Конфиг:  ${OUT_CONF}   (импорт на телефон или QR ниже)"
echo
echo "QR для Android-приложения WireGuard:"
qrencode -t ansiutf8 < "${OUT_CONF}"
echo
echo "Проверь с сервера:  curl -sI https://telegram.org && curl -sI https://core.telegram.org"
echo "Проверь с телефона после подключения, что открывается Telegram."
echo "Если UDP режется DPI — попробуй AmneziaWG или Xray-Reality (см. ANDROID.md)."
