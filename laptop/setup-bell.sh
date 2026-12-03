#!/bin/bash
# Adds the bell to ~/.bashrc (once).
set -e
mkdir -p ~/.config/plum-console
cp "$(dirname "$0")/bell.sh" ~/.config/plum-console/bell.sh
grep -q 'plum-console/bell.sh' ~/.bashrc ||
    printf '\n# Plum Console: bell after long commands\n. ~/.config/plum-console/bell.sh\n' >> ~/.bashrc
echo "Done. Open a new Console tab on the laptop."
