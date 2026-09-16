package com.healthmanager.service;

public class DemoDataDisabledException extends RuntimeException {
    public DemoDataDisabledException() {
        super("演示数据功能已关闭");
    }
}
