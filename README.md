# plum-console

An Android console in black and blue that works like a browser: a title bar, a tabs screen
and a key row you set up in Settings.

Get `plum-console.apk` from the latest [release](https://github.com/mostodont01/plum-console/releases/latest) (Android).

- Every tab is a tmux session on the phone (through Termux's SSH server) or on a laptop (SSH), so it
  survives closing the app. Without tmux it is a plain shell.
- Top bar: tap the name to rename; **Laptop** opens a laptop tab; ＋ a phone tab; the square shows all tabs; ⋮ is Settings.
- Tabs screen: tap a card to switch, swipe it sideways or tap ✕ to close it.
- A laptop tab connects by the name you give, then switches to a direct local-network address if there is one
  (a Tailscale relay can add hundreds of milliseconds).
- On a slow connection, typed characters appear (underlined) before the other end echoes them; not at
  password prompts or in programs that draw their own cursor.
- `termux/setup-fetch.sh` adds a spinning logo to the phone's shell.
- Hold an arrow, Tab, PgUp/PgDn or a single-character key to repeat it.
- When a tab rings the terminal bell out of sight, you get a notification. `laptop/setup-bell.sh` makes
  the laptop's bash ring after long commands; in Claude Code choose terminal bell notifications in `/config`.
  While tabs are connected, a quiet notification keeps them alive (with **Disconnect**).
- Pinch to change the text size. Swipe right (or back) to slide it away to the home screen.
- Settings shows the key row as it looks: drag keys to move them, tap one to edit or remove it.
  Rows share the keys evenly and fill the width.

## Setup
1. Install [Termux](https://termux.dev), then in Console: ⋮ → *Copy setup command for the phone*, run it in Termux.
2. For the laptop: fill in its address and user, copy the laptop command and run it there.

The app makes its own SSH key and pins each server's key the first time it connects.
After a phone restart, run `sshd` in Termux (or use Termux:Boot). If a phone tab finds no `sshd`,
it asks Termux to start it and reconnects. Allow Console to run commands in Termux when asked (the
phone setup command sets `allow-external-apps=true`). Otherwise the tab says so and offers an
**Open Termux** button.

The terminal itself is Termux's (Apache 2.0, see `terminal/NOTICE.md`). Font: Ubuntu, under the Ubuntu
Font Licence. Not affiliated with Canonical. The rest is MIT. Built by GitHub Actions.
