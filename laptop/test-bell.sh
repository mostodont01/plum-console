#!/bin/bash
# Checks in a private tmux server that only a long command rings.
set -e
here=$(cd "$(dirname "$0")" && pwd)
dir=$(mktemp -d)
trap 'tmux -L bell-test kill-server 2>/dev/null || true; rm -rf "$dir"' EXIT
printf 'PLUM_BELL_AFTER=2\n. %s/bell.sh\n' "$here" > "$dir/rc"
tmux -L bell-test -f /dev/null new-session -d -s plum-1 "bash --rcfile $dir/rc -i"
tmux -L bell-test pipe-pane -t plum-1 -o "cat >> $dir/out"
sleep 1
rings() { tr -cd '\a' < <(sed 's/\x1b][^\x07]*\x07//g' "$dir/out") | wc -c; }
tmux -L bell-test send-keys -t plum-1 'true' Enter
sleep 1
[ "$(rings)" = 0 ] || { echo "a short command rang"; exit 1; }
tmux -L bell-test send-keys -t plum-1 'sleep 3' Enter
sleep 5
[ "$(rings)" = 1 ] || { echo "expected one ring, got $(rings)"; exit 1; }
echo "bell ok"
