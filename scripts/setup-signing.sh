#!/data/data/com.termux/files/usr/bin/bash
# Создаёт ключ подписи на телефоне и кладёт 4 секрета в GitHub. Пароль никуда не выводится.
set -euo pipefail

REPO="5txud5com-cmyk/RootEase"
DIR="$HOME/rootease-signing"
KEY="$DIR/release.keystore"

pkg install -y openjdk-17 gh
gh auth status >/dev/null 2>&1 || gh auth login

mkdir -p "$DIR"
chmod 700 "$DIR"
read -rsp "Пароль ключа (не меньше 6 символов): " PASS; echo
[ "${#PASS}" -ge 6 ] || { echo "Слишком короткий пароль"; exit 1; }
export PASS

if [ -f "$KEY" ]; then
    echo "Ключ уже есть, использую его: $KEY"
    keytool -list -keystore "$KEY" -storepass:env PASS -alias rootease >/dev/null \
        || { echo "Неверный пароль"; exit 1; }
else
    read -rsp "Повторите пароль: " AGAIN; echo
    [ "$PASS" = "$AGAIN" ] || { echo "Пароли не совпали"; exit 1; }
    keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -alias rootease \
        -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=RootEase" -storepass:env PASS
fi

base64 -w0 "$KEY" | gh secret set KEYSTORE_BASE64 --repo "$REPO"
printf '%s' "$PASS" | gh secret set KEYSTORE_PASSWORD --repo "$REPO"
printf '%s' "rootease" | gh secret set KEY_ALIAS --repo "$REPO"
printf '%s' "$PASS" | gh secret set KEY_PASSWORD --repo "$REPO"

echo "Готово. Сохраните $KEY и пароль вне телефона: без них нельзя выпускать обновления."
