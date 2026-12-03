package com.termux.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Guesses how typed characters will appear before the far end answers, as mosh does. Guesses are only
 * shown once one of the current line has come true, so nothing shows at a password prompt.
 */
public final class Predictor {
    private static final long GIVE_UP_MS = 2000;

    public static final class Guess {
        public final int column, row;
        public final char c;
        final long typedAt;

        Guess(int column, int row, char c, long typedAt) {
            this.column = column;
            this.row = row;
            this.c = c;
            this.typedAt = typedAt;
        }
    }

    public interface Screen {
        char at(int column, int row);
    }

    private final List<Guess> mPending = new ArrayList<>();
    private boolean mConfident;

    /** One byte on its way to the far end, with the cursor as the screen shows it now. */
    public void typed(int b, int cursorColumn, int cursorRow, int columns, long now) {
        expire(now);
        if (b == 127 && !mPending.isEmpty()) {
            mPending.remove(mPending.size() - 1);
        } else if (b >= 32 && b < 127) {
            Guess last = mPending.isEmpty() ? null : mPending.get(mPending.size() - 1);
            int column = last == null ? cursorColumn : last.column + 1;
            // Line wrapping differs between programs, so don't guess there.
            if (column < columns - 1) mPending.add(new Guess(column, last == null ? cursorRow : last.row, (char) b, now));
        } else {
            reset();
        }
    }

    /** The far end has drawn something: drop what came true, and everything if a guess was wrong. */
    public void update(Screen screen, int cursorColumn, int cursorRow, long now) {
        expire(now);
        while (!mPending.isEmpty()) {
            Guess g = mPending.get(0);
            boolean passed = cursorRow == g.row && cursorColumn > g.column;
            if (passed && screen.at(g.column, g.row) == g.c) {
                mPending.remove(0);
                // A space matches an empty cell, so it proves nothing.
                if (g.c != ' ') mConfident = true;
            } else {
                if (passed || cursorRow != g.row) reset();
                return;
            }
        }
    }

    public void reset() {
        mPending.clear();
        mConfident = false;
    }

    private void expire(long now) {
        if (!mPending.isEmpty() && now - mPending.get(0).typedAt > GIVE_UP_MS) reset();
    }

    public List<Guess> visible() {
        return mConfident ? Collections.unmodifiableList(mPending) : Collections.<Guess>emptyList();
    }
}
