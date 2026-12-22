package com.fortuneboot.infrastructure.thread;

/**
 * 异步日志与后台轻量任务线程池常量配置
 * <p>
 * 【工程陷阱说明 / 防误报】：
 * 本系统同时支持 SQLite（单连接写库 maximum-pool-size=1）与 MySQL 部署。
 * 核心线程数按适度并发（CORE=8, MAX=32, SCHEDULED=4）收敛，避免固定常驻 50~200 个后台线程在 SQLite 单写模式下争抢同一连接或浪费内存。
 *
 * @author valarchie
 */
public class ThreadConfig {

    public static final int CORE_POOL_SIZE = 8;

    public static final int MAX_POOL_SIZE = 32;

    public static final int SCHEDULED_CORE_POOL_SIZE = 4;

    public static final int QUEUE_CAPACITY = 1000;

    public static final int KEEP_ALIVE_SECONDS = 300;

    /**
     * 操作延迟10毫秒
     */
    public static final int OPERATE_DELAY_TIME = 10;

    private ThreadConfig() {
    }
}
