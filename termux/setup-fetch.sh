#!/data/data/com.termux/files/usr/bin/bash
# Builds github.com/areofyl/fetch in Termux and shows its spinning Windows logo in new shells.
set -e
# fetch takes its logos from fastfetch; without it you get a penguin.
pkg install -y git clang make fastfetch
src="$HOME/.local/src/fetch"
[ -d "$src" ] || git clone https://github.com/areofyl/fetch "$src"
git -C "$src" checkout -q ddf360c
make -C "$src" CC=clang
install -m 755 "$src/fetch" "$PREFIX/bin/fetch"

touch "$HOME/.bashrc"
grep -q 'fetch -l windows' "$HOME/.bashrc" || cat >> "$HOME/.bashrc" <<'RC'

# Spinning logo; any key stops it.
case $- in *i*) command -v fetch >/dev/null && fetch -l windows ;; esac
RC
# Login shells, as Console opens them, don't read .bashrc by themselves.
grep -qs '\.bashrc' "$HOME/.bash_profile" || echo '[ -f ~/.bashrc ] && . ~/.bashrc' >> "$HOME/.bash_profile"
echo "Done. Open a new tab. Edit ~/.bashrc with: nano ~/.bashrc"
