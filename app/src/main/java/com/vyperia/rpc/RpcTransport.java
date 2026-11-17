package com.vyperia.rpc;

interface RpcTransport {
    boolean active();
    boolean connecting();
    void connect(long appId);
    boolean set(String name,String details,String state,long start,String image);
    void close();
    default void poll(){}
    default void prepareStop(){}
}
