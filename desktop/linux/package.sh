#!/usr/bin/env bash
# Genera AppImage y .run a partir de la app ya compilada con
#   ./gradlew -PcoreOnly=true :desktop:createDistributable
# Uso: desktop/linux/package.sh <versión> <carpeta de salida>
set -euo pipefail

VERSION="$1"
OUT="$(mkdir -p "$2" && cd "$2" && pwd)"
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
APP="$ROOT/desktop/build/compose/binaries/main/app/AgenteBolsa"
WORK="$(mktemp -d)"

test -x "$APP/bin/AgenteBolsa" || { echo "No se encuentra la app compilada en $APP" >&2; exit 1; }

# --- AppImage ---
APPDIR="$WORK/AgenteBolsa.AppDir"
mkdir -p "$APPDIR"
cp -a "$APP" "$APPDIR/AgenteBolsa"
cp "$HERE/AppRun" "$APPDIR/AppRun"
cp "$HERE/agente-bolsa.desktop" "$APPDIR/agente-bolsa.desktop"
cp "$ROOT/desktop/icons/icon.png" "$APPDIR/agente-bolsa.png"
ln -s agente-bolsa.png "$APPDIR/.DirIcon"
chmod +x "$APPDIR/AppRun"

TOOL="$WORK/appimagetool"
curl -fsSL -o "$TOOL" https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage
chmod +x "$TOOL"
APPIMAGE_EXTRACT_AND_RUN=1 ARCH=x86_64 "$TOOL" --no-appstream "$APPDIR" "$OUT/AgenteBolsa-$VERSION-linux-x86_64.AppImage"

# --- Instalador .run (makeself) ---
STAGE="$WORK/run"
mkdir -p "$STAGE"
cp -a "$APP" "$STAGE/AgenteBolsa"
cp "$HERE/install.sh" "$HERE/agente-bolsa.desktop" "$STAGE/"
cp "$ROOT/desktop/icons/icon.png" "$STAGE/agente-bolsa.png"
chmod +x "$STAGE/install.sh"
makeself --gzip --nox11 "$STAGE" "$OUT/AgenteBolsa-$VERSION-linux-x64.run" "Agente Bolsa $VERSION" ./install.sh

rm -rf "$WORK"
ls -la "$OUT"
