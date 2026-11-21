package com.vyperia.rpc;

interface RpcTransport {
    enum Receipt { ACK, SUBMITTED, ERROR }

    interface Events {
        void status(String status);
        void ready();
        void result(Receipt receipt);
    }

    boolean active();
    boolean connecting();
    void connect(long appId);
    boolean set(Presence presence);
    void close();
    default void poll() {}
    default void prepareStop() {}
}
