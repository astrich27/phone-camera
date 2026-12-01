package com.phonecam;

import java.io.BufferedOutputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * TCP-сервер, в который телефон пишет H.264. На ноутбуке его слушает ffmpeg
 * через adb forward tcp:PORT (или напрямую по Wi-Fi).
 *
 * Один клиент в каждый момент: новое подключение вытесняет старое.
 */
public final class TcpServer {

    public interface Listener {
        void onListening(int port);

        void onClientConnected(String address);

        void onClientDisconnected();

        void onError(String message);
    }

    private final int port;
    private final Listener listener;
    private final Object lock = new Object();

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private Socket client;
    private OutputStream clientOut;
    private volatile boolean running;

    public TcpServer(int port, Listener listener) {
        this.port = port;
        this.listener = listener;
    }

    /** true — слушаем порт; false — порт занят, причина в onError. */
    public boolean start() {
        try {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            s.bind(new java.net.InetSocketAddress(port));
            serverSocket = s;
        } catch (Exception e) {
            listener.onError("Порт " + port + " занят: " + e.getMessage());
            return false;
        }
        running = true;
        listener.onListening(port);
        acceptThread = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "phonecam-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return true;
    }

    private void acceptLoop() {
        ServerSocket s = serverSocket;
        while (running && s != null && !s.isClosed()) {
            Socket incoming;
            try {
                incoming = s.accept();
            } catch (Exception e) {
                break;
            }
            try {
                incoming.setTcpNoDelay(true);
                incoming.setSendBufferSize(1 << 18);
            } catch (Exception ignored) {
                // не критично: буфер по умолчанию тоже работает
            }
            String addr;
            try {
                addr = incoming.getInetAddress() == null ? "?" : incoming.getInetAddress().getHostAddress();
            } catch (Exception ignored) {
                addr = "?";
            }
            synchronized (lock) {
                closeClientQuiet();
                client = incoming;
                try {
                    clientOut = new BufferedOutputStream(incoming.getOutputStream(), 1 << 17);
                } catch (Exception e) {
                    closeClientQuiet();
                    continue;
                }
            }
            listener.onClientConnected(addr);
        }
    }

    public boolean isClientConnected() {
        synchronized (lock) {
            return clientOut != null;
        }
    }

    /**
     * Пишет готовый Annex B буфер. Возвращает false, если клиента нет или
     * соединение оборвалось (тогда кадр просто теряется — поток продолжается).
     */
    public boolean write(byte[] data) {
        synchronized (lock) {
            if (clientOut == null) return false;
            try {
                clientOut.write(data);
                clientOut.flush();
                return true;
            } catch (Exception e) {
                closeClientQuiet();
            }
        }
        listener.onClientDisconnected();
        return false;
    }

    /** Отключить текущего клиента (например, перед отправкой SPS/PPS новому). */
    public void disconnectClient() {
        boolean had;
        synchronized (lock) {
            had = clientOut != null;
            closeClientQuiet();
        }
        if (had) listener.onClientDisconnected();
    }

    public void stop() {
        running = false;
        ServerSocket s = serverSocket;
        serverSocket = null;
        try {
            if (s != null) s.close();
        } catch (Exception ignored) {
            // сокет уже закрыт
        }
        boolean had;
        synchronized (lock) {
            had = clientOut != null;
            closeClientQuiet();
        }
        if (had) listener.onClientDisconnected();
        acceptThread = null;
    }

    public int getPort() {
        return port;
    }

    private void closeClientQuiet() {
        clientOut = null;
        Socket c = client;
        client = null;
        try {
            if (c != null) c.close();
        } catch (Exception ignored) {
            // соединение уже разорвано
        }
    }
}
