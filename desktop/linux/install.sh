#!/bin/sh
# Instalador del paquete .run de Agente Bolsa. No necesita permisos de administrador:
# se instala para tu usuario en ~/.local (o en /opt si lo ejecutas como root).
set -e

if [ "$(id -u)" = "0" ]; then
    DEST=/opt/agente-bolsa
    BIN=/usr/local/bin
    APPS=/usr/share/applications
    ICONS=/usr/share/icons/hicolor/512x512/apps
else
    DATA="${XDG_DATA_HOME:-$HOME/.local/share}"
    DEST="$DATA/agente-bolsa"
    BIN="$HOME/.local/bin"
    APPS="$DATA/applications"
    ICONS="$DATA/icons/hicolor/512x512/apps"
fi

echo "Instalando Agente Bolsa en $DEST ..."
rm -rf "$DEST"
mkdir -p "$DEST" "$BIN" "$APPS" "$ICONS"
cp -a AgenteBolsa/. "$DEST/"
cp agente-bolsa.png "$ICONS/agente-bolsa.png"
ln -sf "$DEST/bin/AgenteBolsa" "$BIN/agente-bolsa"
sed "s|^Exec=.*|Exec=\"$DEST/bin/AgenteBolsa\"|" agente-bolsa.desktop > "$APPS/agente-bolsa.desktop"

cat > "$DEST/desinstalar.sh" <<UNINSTALL
#!/bin/sh
# Quita Agente Bolsa. Tus ajustes (~/.config/agente-bolsa) no se borran.
rm -f "$BIN/agente-bolsa" "$APPS/agente-bolsa.desktop" "$ICONS/agente-bolsa.png"
rm -rf "$DEST"
echo "Agente Bolsa desinstalado."
UNINSTALL
chmod +x "$DEST/desinstalar.sh"

command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$APPS" >/dev/null 2>&1 || true

echo "Listo. Búscalo en el menú de aplicaciones como «Agente Bolsa» o ejecuta: $BIN/agente-bolsa"
echo "Para desinstalarlo: $DEST/desinstalar.sh"
