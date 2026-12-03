# Rings the terminal bell after a long command in a Plum Console tab, so the phone can notify.
if [[ $- == *i* && -n $TMUX ]] && [[ $(tmux display-message -p '#S' 2>/dev/null) == plum-* ]]; then
    # PS0 is expanded just before a command runs; this notes the time and prints nothing.
    PS0='${PS0:0:$((__plum_t = SECONDS, 0))}'"$PS0"
    __plum_bell() {
        if [[ -n $__plum_t ]] && ((SECONDS - __plum_t >= ${PLUM_BELL_AFTER:-20})); then printf '\a'; fi
        unset __plum_t
    }
    PROMPT_COMMAND="__plum_bell${PROMPT_COMMAND:+;$PROMPT_COMMAND}"
fi
