Terminal emulator and view from [termux-app](https://github.com/termux/termux-app) v0.118.3
(`terminal-emulator`, `terminal-view`), based on Android Terminal Emulator, Apache License 2.0.

Changed: `JNI.java` removed; `TerminalSession.java` rewritten to run over a `Transport`
(an SSH channel here) instead of a local process; `Transport.java` added.
