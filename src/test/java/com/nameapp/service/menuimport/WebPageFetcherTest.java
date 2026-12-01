package com.nameapp.service.menuimport;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.*;

class WebPageFetcherTest {

    private static boolean isPublic(String ip) throws Exception {
        return WebPageFetcher.isPublic(InetAddress.getByName(ip));
    }

    @Test
    void refusesLocalAndPrivateAddresses() throws Exception {
        for (String ip : new String[]{"127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.178.1", "169.254.169.254",
                "0.0.0.0", "100.64.0.1", "::1", "fd00::1", "fe80::1", "::ffff:127.0.0.1", "::ffff:10.0.0.1"}) {
            assertFalse(isPublic(ip), ip);
        }
    }

    @Test
    void allowsPublicAddresses() throws Exception {
        assertTrue(isPublic("93.184.215.14"));
        assertTrue(isPublic("2606:4700::6810:84e5"));
    }

    @Test
    void refusesLocalhostUrls() {
        WebPageFetcher fetcher = new WebPageFetcher();
        assertThrows(MenuImportException.class, () -> fetcher.fetch("http://localhost:38443/h2-console"));
        assertThrows(MenuImportException.class, () -> fetcher.fetch("http://127.0.0.1/"));
        assertThrows(MenuImportException.class, () -> fetcher.fetch("file:///etc/passwd"));
    }
}
