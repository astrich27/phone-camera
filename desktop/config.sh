# Конфигурация phonecam. Можно переопределить переменными окружения.

# Виртуальная камера (v4l2loopback), которую видят браузеры/Meet/OBS
V4L2_DEVICE="${V4L2_DEVICE:-/dev/video10}"

# TCP-порт приёма H.264 с телефона (пробрасывается через adb forward)
TCP_PORT="${TCP_PORT:-5000}"

# Ожидаемое разрешение (информационно; ffmpeg берёт размер из потока)
RES="${RES:-1920x1080}"

APP_PKG="${APP_PKG:-com.phonecam}"
ACTIVITY="${ACTIVITY:-com.phonecam/.MainActivity}"

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="$PROJECT_DIR/app/build/phonecam.apk"

STATE_DIR="${XDG_STATE_HOME:-$HOME/.local/state}/phonecam"
LOG_DIR="$STATE_DIR"
FFMPEG_LOG="$LOG_DIR/ffmpeg.log"
PIDFILE="$LOG_DIR/pipeline.pid"
STOP_FILE="$LOG_DIR/stop"

# Автоматическая цветокоррекция: off | soft | strong
COLOR_GRADE="${COLOR_GRADE:-soft}"
COLOR_FILE="$LOG_DIR/color"
