package com.termux.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** What a terminal session talks to. All methods except resize may block and run off the main thread. */
public interface Transport {
    void connect() throws Exception;
    InputStream input() throws IOException;
    OutputStream output() throws IOException;
    /** Called before connect with the first size, and on every change. */
    void resize(int columns, int rows, int widthPixels, int heightPixels);
    void close();
}
