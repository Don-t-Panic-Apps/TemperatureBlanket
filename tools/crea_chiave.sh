#!/usr/bin/env bash
# Crea la chiave che firma l'app e la affida ai segreti di GitHub. Da eseguire una volta sola, sul proprio computer.
# Servono keytool (incluso in ogni JDK) e gh, già collegato con "gh auth login".
set -euo pipefail

repo="Don-t-Panic-Apps/TemperatureBlanket"
file="${1:-$HOME/temperature-blanket.jks}"
[ -e "$file" ] && { echo "$file esiste già: non lo sovrascrivo."; exit 1; }

read -r -s -p "Scegli una password (almeno 6 caratteri): " password; echo
read -r -s -p "Ripetila: " again; echo
[ "$password" = "$again" ] || { echo "Le password non coincidono."; exit 1; }

export password
keytool -genkeypair -keystore "$file" -storetype PKCS12 -alias temperature-blanket -keyalg RSA -keysize 4096 \
  -validity 20000 -dname "CN=Temperature Blanket" -storepass:env password -keypass:env password
base64 < "$file" | tr -d '\n' | gh secret set SIGNING_KEYSTORE_BASE64 --repo "$repo"
printf '%s' "$password" | gh secret set SIGNING_PASSWORD --repo "$repo"

echo "Fatto. Conserva $file e la password in un posto sicuro: senza, gli aggiornamenti non si installano più."
