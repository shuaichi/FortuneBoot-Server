package com.fortuneboot.common.utils.ip;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class IpUtilTest {

    @Test
    void isInnerIp() {
        Assertions.assertTrue(IpUtil.isInnerIp("127.0.0.1"));
        Assertions.assertTrue(IpUtil.isInnerIp("0:0:0:0:0:0:0:1"));
        Assertions.assertTrue(IpUtil.isInnerIp("::1"));
        Assertions.assertTrue(IpUtil.isInnerIp("localhost"));
        Assertions.assertTrue(IpUtil.isInnerIp("192.168.1.1"));
        Assertions.assertTrue(IpUtil.isInnerIp("10.32.1.1"));
        Assertions.assertTrue(IpUtil.isInnerIp("172.16.1.1"));
        Assertions.assertFalse(IpUtil.isInnerIp("110.81.189.80"));
        Assertions.assertFalse(IpUtil.isInnerIp(null));
        Assertions.assertFalse(IpUtil.isInnerIp(""));
        Assertions.assertFalse(IpUtil.isInnerIp("   "));
        Assertions.assertFalse(IpUtil.isInnerIp("evil-localhost.invalid.example"));
        Assertions.assertFalse(IpUtil.isInnerIp("192.168.1.1.evil.example"));
        Assertions.assertFalse(IpUtil.isInnerIp("a:b"));
        Assertions.assertFalse(IpUtil.isInnerIp("cafe:dead.beef"));
        Assertions.assertFalse(IpUtil.isInnerIp("1:2:3:4:5:6:7:8:9"));
    }

    @Test
    void isLocalHost() {
        Assertions.assertTrue(IpUtil.isLocalHost("127.0.0.1"));
        Assertions.assertTrue(IpUtil.isLocalHost("0:0:0:0:0:0:0:1"));
        Assertions.assertTrue(IpUtil.isLocalHost("[::1]"));
        Assertions.assertTrue(IpUtil.isLocalHost("localhost"));
        Assertions.assertTrue(IpUtil.isLocalHost("192.168.1.1"));
        Assertions.assertTrue(IpUtil.isLocalHost("10.32.1.1"));
        Assertions.assertTrue(IpUtil.isLocalHost("172.16.1.1"));
        Assertions.assertFalse(IpUtil.isLocalHost("110.81.189.80"));
        Assertions.assertFalse(IpUtil.isLocalHost(null));
        Assertions.assertFalse(IpUtil.isLocalHost(""));
        Assertions.assertFalse(IpUtil.isLocalHost("attacker.nonexistent.invalid"));
        Assertions.assertFalse(IpUtil.isLocalHost("a:b"));
        Assertions.assertFalse(IpUtil.isLocalHost("[cafe:dead.beef]"));
    }

}
