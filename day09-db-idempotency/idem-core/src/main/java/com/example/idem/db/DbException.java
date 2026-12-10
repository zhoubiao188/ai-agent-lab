package com.example.idem.db;

/** 把受检 SQLException 包成非受检,免得每个调用点都 try/catch 一遍。 */
public class DbException extends RuntimeException {

    public DbException(String message, Throwable cause) {
        super(message, cause);
    }

    public DbException(String message) {
        super(message);
    }
}
