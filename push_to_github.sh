#!/usr/bin/env bash
set -euo pipefail
if ! command -v git >/dev/null 2>&1; then
  pkg install -y git
fi
[ -d ".git" ] || git init -b main
if [ -z "$(git config user.name || true)" ]; then
  read -r -p "Seu nome para o Git: " GIT_NAME
  git config user.name "$GIT_NAME"
fi
if [ -z "$(git config user.email || true)" ]; then
  read -r -p "Seu e-mail do GitHub: " GIT_EMAIL
  git config user.email "$GIT_EMAIL"
fi
REPO_URL="${1:-}"
if [ -z "$REPO_URL" ]; then
  read -r -p "URL do repositório GitHub: " REPO_URL
fi
if git remote get-url origin >/dev/null 2>&1; then
  git remote set-url origin "$REPO_URL"
else
  git remote add origin "$REPO_URL"
fi
git add -A
git diff --cached --quiet || git commit -m "${2:-feat: GameUniverse Controle V9 com Pareamento TV Wi-Fi e Design PlayStation}"
git push -u origin main
echo "[OK] Enviado para o GitHub! A aba Actions vai compilar o APK automaticamente."
