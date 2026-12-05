#!/usr/bin/env bash
set -euo pipefail

# Configure UFW firewall for QLDanhGiaQuaTrinhHocTap VPS
# Only SSH (22/tcp) and Unified TLS Socket (9443/tcp) are exposed publicly.
# MySQL (3306/tcp) remains bound to 127.0.0.1 only.

ufw default deny incoming
ufw default allow outgoing
ufw allow 22/tcp comment 'SSH Admin'
ufw allow 9443/tcp comment 'Unified TLS Socket Gateway'
ufw deny 3306/tcp comment 'Block external MySQL'
ufw --force enable
ufw status verbose
