#!/usr/bin/env bash
# Читает H.264 с телефона (TCP) и отдаёт декодированные кадры в v4l2loopback.
# Держит ffmpeg живым и не засоряет лог повторами при обрыве связи.
set -uo pipefail

: "${V4L2_DEVICE:?V4L2_DEVICE не задан}"
: "${TCP_PORT:?TCP_PORT не задан}"
: "${LOGFILE:?LOGFILE не задан}"

mkdir -p "$(dirname "$LOGFILE")"

GRADE="${COLOR_GRADE:-soft}"
if [ -n "${COLOR_FILE:-}" ] && [ -f "$COLOR_FILE" ]; then
    GRADE="$(tr -d '\r\n' <"$COLOR_FILE")"
fi

SOFT_VF="colorchannelmixer=rr=1.005:rg=-0.077:rb=-0.008:gr=-0.023:gg=1.006:gb=-0.008:br=-0.023:bg=-0.077:bb=1.099,eq=contrast=1.10:gamma=0.97,vibrance=intensity=0.22,unsharp=3:3:0.4:3:3:0"
STRONG_VF="colorchannelmixer=rr=0.981:rg=-0.131:rb=-0.013:gr=-0.039:gg=1.051:gb=-0.013:br=-0.038:bg=-0.126:bb=1.134,eq=contrast=1.13:gamma=0.96,vibrance=intensity=0.32,unsharp=5:5:0.5:5:5:0"

case "$GRADE" in
    off|none|0|false) VF="" ;;
    strong|iphone) VF="$STRONG_VF" ;;
    *) VF="$SOFT_VF" ;;
esac

VF_ARGS=()
[ -n "$VF" ] && VF_ARGS=(-vf "$VF")

child=""
last_note=""

log() { printf '[%s] %s\n' "$(date +%T)" "$*" >>"$LOGFILE"; }

cleanup() {
    if [ -n "$child" ] && kill -0 "$child" 2>/dev/null; then
        kill -TERM "$child" 2>/dev/null
        wait "$child" 2>/dev/null
    fi
    log "пайплайн остановлен"
    exit 0
}
trap cleanup TERM INT HUP

rotate() {
    if [ -f "$LOGFILE" ] && [ "$(stat -c %s "$LOGFILE" 2>/dev/null || echo 0)" -gt 5000000 ]; then
        tail -n 200 "$LOGFILE" >"$LOGFILE.tmp" && mv "$LOGFILE.tmp" "$LOGFILE"
    fi
}

note_ffmpeg_output() {
    local file="$1"
    [ -s "$file" ] || return 0
    local line
    while IFS= read -r line; do
        [ -n "$line" ] || continue
        case "$line" in
            *"Connection refused"*|*"Connection reset"*|*"Immediate exit"*) continue ;;
            *"Error opening input file tcp"*) continue ;;
            *"Non-monotonic DTS"*) continue ;;
            *"deprecated pixel format"*) continue ;;
        esac
        if [ "$line" = "$last_note" ]; then continue; fi
        last_note="$line"
        log "ffmpeg: $line"
    done <"$file"
}

log "старт: $V4L2_DEVICE <- tcp://127.0.0.1:$TCP_PORT, цвет: ${GRADE}"

while :; do
    if [ -n "${STOP_FILE:-}" ] && [ -f "$STOP_FILE" ]; then
        log "найден stop-файл, выходим"
        break
    fi
    rotate

    OUT="$(mktemp "${TMPDIR:-/tmp}/phonecam-ffmpeg.XXXXXX")"
    ffmpeg -hide_banner -loglevel warning -nostdin \
        -fflags nobuffer -flags low_delay -avioflags direct -max_delay 0 \
        -probesize 1000000 -analyzeduration 1000000 -err_detect ignore_err \
        -f h264 -i "tcp://127.0.0.1:${TCP_PORT}" \
        "${VF_ARGS[@]}" \
        -fps_mode passthrough -pix_fmt yuv420p -vcodec rawvideo \
        -f v4l2 "$V4L2_DEVICE" >"$OUT" 2>&1 &
    child=$!
    wait "$child"
    rc=$?
    child=""
    note_ffmpeg_output "$OUT"
    rm -f "$OUT"

    case "$rc" in
        0) log "ffmpeg завершился штатно, перезапуск через 1 с" ;;
        *) log "ffmpeg завершился (код $rc), перезапуск через 1 с" ;;
    esac
    sleep 1
done

log "выход из цикла"
