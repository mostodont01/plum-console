package com.termux.terminal;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;

/** A terminal emulator coupled to a {@link Transport}. Emulation and callbacks happen on the main thread. */
public final class TerminalSession extends TerminalOutput {

    private static final int MSG_NEW_INPUT = 1;
    private static final int MSG_ENDED = 4;

    TerminalEmulator mEmulator;
    private TerminalSessionClient mClient;
    private final Transport mTransport;
    private final Integer mTranscriptRows;
    private final String mGreeting;
    private final ByteQueue mIncoming = new ByteQueue(4096);
    /** Unbounded, so a slow network never blocks the main thread. */
    private final LinkedBlockingQueue<byte[]> mOutgoing = new LinkedBlockingQueue<>();
    private final ExecutorService mControl = Executors.newSingleThreadExecutor();
    private volatile boolean mRunning = true;
    private Thread mWriter;
    public final Predictor predictor = new Predictor();
    /** When the oldest not yet answered input was typed, for the echo timing log. */
    private volatile long mTypedAt, mSentAt, mReceivedAt;
    private final Handler mHandler;

    public TerminalSession(Transport transport, Integer transcriptRows, TerminalSessionClient client, String greeting) {
        mGreeting = greeting;
        mTransport = transport;
        mTranscriptRows = transcriptRows;
        mClient = client;
        final byte[] buffer = new byte[4096];
        mHandler = new Handler(Looper.getMainLooper()) {
            @Override
            public void handleMessage(Message msg) {
                int read;
                while ((read = mIncoming.read(buffer, false)) > 0) {
                    mEmulator.append(buffer, read);
                    predictor.update((column, row) -> {
                        String cell = mEmulator.getScreen().getSelectedText(column, row, column, row);
                        return cell.isEmpty() ? ' ' : cell.charAt(0);
                    }, mEmulator.getCursorCol(), mEmulator.getCursorRow(), SystemClock.uptimeMillis());
                    mClient.onTextChanged(TerminalSession.this);
                    if (mTypedAt != 0 && mReceivedAt != 0) {
                        long now = SystemClock.uptimeMillis();
                        Log.d("echo", "send " + (mSentAt - mTypedAt) + " ms, answer " + (mReceivedAt - mSentAt)
                            + " ms, show " + (now - mReceivedAt) + " ms");
                        mTypedAt = 0;
                    }
                }
                if (msg.what == MSG_ENDED && mRunning) {
                    mRunning = false;
                    shutDown();
                    String reason = msg.obj == null ? "Disconnected" : (String) msg.obj;
                    byte[] text = ("\r\n[" + reason + " - press Enter to reconnect]").getBytes(StandardCharsets.UTF_8);
                    mEmulator.append(text, text.length);
                    mClient.onTextChanged(TerminalSession.this);
                    mClient.onSessionFinished(TerminalSession.this);
                }
            }
        };
    }

    public void updateTerminalSessionClient(TerminalSessionClient client) {
        mClient = client;
        if (mEmulator != null) mEmulator.updateTerminalSessionClient(client);
    }

    public void updateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mEmulator == null) {
            mEmulator = new TerminalEmulator(this, columns, rows, cellWidthPixels, cellHeightPixels, mTranscriptRows, mClient);
            mTransport.resize(columns, rows, columns * cellWidthPixels, rows * cellHeightPixels);
            // Something to look at while a slow network connects; the far end clears the screen.
            byte[] hello = (mGreeting + "\r\n").getBytes(StandardCharsets.UTF_8);
            mEmulator.append(hello, hello.length);
            mClient.onTextChanged(this);
            start();
        } else {
            mEmulator.resize(columns, rows, cellWidthPixels, cellHeightPixels);
            if (mRunning) mControl.execute(() -> mTransport.resize(columns, rows, columns * cellWidthPixels, rows * cellHeightPixels));
        }
    }

    private void start() {
        new Thread("TerminalReader") {
            @Override
            public void run() {
                String error = null;
                try {
                    mTransport.connect();
                    InputStream in = mTransport.input();
                    startWriter(mTransport.output());
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (read == 0) continue;
                        if (mTypedAt != 0 && mReceivedAt == 0) mReceivedAt = SystemClock.uptimeMillis();
                        if (!mIncoming.write(buffer, 0, read)) return;
                        mHandler.sendEmptyMessage(MSG_NEW_INPUT);
                    }
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
                mHandler.sendMessage(mHandler.obtainMessage(MSG_ENDED, error));
            }
        }.start();
    }

    private synchronized void startWriter(OutputStream out) {
        if (!mRunning) return;
        mWriter = new Thread("TerminalWriter") {
            @Override
            public void run() {
                try {
                    while (mRunning) {
                        out.write(mOutgoing.take());
                        out.flush();
                        if (mSentAt == 0) mSentAt = SystemClock.uptimeMillis();
                    }
                } catch (IOException | InterruptedException e) {
                    // The reader reports the end of the connection.
                }
            }
        };
        mWriter.start();
    }

    private synchronized void shutDown() {
        mIncoming.close();
        if (mWriter != null) mWriter.interrupt();
        mControl.execute(mTransport::close);
        mControl.shutdown();
    }

    /** Close on purpose: no message and no onSessionFinished. */
    public void finishIfRunning() {
        if (!mRunning) return;
        mRunning = false;
        shutDown();
    }

    @Override
    public void write(byte[] data, int offset, int count) {
        if (!mRunning || count <= 0) return;
        byte[] copy = new byte[count];
        System.arraycopy(data, offset, copy, 0, count);
        if (mTypedAt == 0) {
            mSentAt = 0;
            mReceivedAt = 0;
            mTypedAt = SystemClock.uptimeMillis();
        }
        mOutgoing.add(copy);
        if (mEmulator != null) {
            // Programs that hide the cursor draw their own, so there is nothing to guess from.
            if (count == 1 && mEmulator.isCursorEnabled()) {
                predictor.typed(copy[0] & 0xff, mEmulator.getCursorCol(), mEmulator.getCursorRow(),
                    mEmulator.mColumns, SystemClock.uptimeMillis());
                mClient.onTextChanged(this);
            } else {
                predictor.reset();
            }
        }
    }

    public void writeCodePoint(boolean prependEscape, int codePoint) {
        String text = (prependEscape ? "\u001b" : "") + new String(Character.toChars(codePoint));
        write(text.getBytes(StandardCharsets.UTF_8), 0, text.getBytes(StandardCharsets.UTF_8).length);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    public String getTitle() {
        return mEmulator == null ? null : mEmulator.getTitle();
    }

    public boolean isRunning() {
        return mRunning;
    }

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mClient.onTitleChanged(this);
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        mClient.onCopyTextToClipboard(this, text);
    }

    @Override
    public void onPasteTextFromClipboard() {
        mClient.onPasteTextFromClipboard(this);
    }

    @Override
    public void onBell() {
        mClient.onBell(this);
    }

    @Override
    public void onColorsChanged() {
        mClient.onColorsChanged(this);
    }
}
