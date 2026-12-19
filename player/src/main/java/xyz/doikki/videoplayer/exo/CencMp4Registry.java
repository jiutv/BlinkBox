package xyz.doikki.videoplayer.exo;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 红果加密视频（CENC MP4）的地址 → 内容密钥注册表。
 * 由业务层解析播放地址后登记，播放器按地址取出密钥并用 CencMp4DataSource 解密播放。
 */
public final class CencMp4Registry {

    private static final int MAX_KEYS = 16;
    private static final int MAX_PREPARED = 4;

    private static final Map<String, String> KEYS =
            new LinkedHashMap<String, String>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_KEYS;
                }
            };

    private static final Map<String, CachedPrepared> PREPARED =
            new LinkedHashMap<String, CachedPrepared>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedPrepared> eldest) {
                    return size() > MAX_PREPARED;
                }
            };

    static final class CachedPrepared {
        final CencMp4Crypto.Prepared prepared;
        final long total;

        CachedPrepared(CencMp4Crypto.Prepared prepared, long total) {
            this.prepared = prepared;
            this.total = total;
        }
    }

    private CencMp4Registry() {
    }

    /** 登记某个视频地址的 16 字节 AES 内容密钥（32 位十六进制字符串）。 */
    public static void registerKey(String url, String hexKey) {
        if (url == null || hexKey == null) return;
        String key = hexKey.trim().toLowerCase(Locale.ROOT);
        if (key.length() != 32) return;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return;
        }
        synchronized (KEYS) {
            KEYS.put(url, key);
        }
    }

    public static byte[] keyFor(String url) {
        if (url == null) return null;
        String hex;
        synchronized (KEYS) {
            hex = KEYS.get(url);
        }
        if (hex == null) return null;
        try {
            byte[] key = new byte[16];
            for (int i = 0; i < 16; i++) {
                key[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            }
            return key;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static CachedPrepared cachedPrepared(String url) {
        synchronized (PREPARED) {
            return PREPARED.get(url);
        }
    }

    static void cachePrepared(String url, CencMp4Crypto.Prepared prepared, long total) {
        synchronized (PREPARED) {
            PREPARED.put(url, new CachedPrepared(prepared, total));
        }
    }

    public static void clear() {
        synchronized (KEYS) {
            KEYS.clear();
        }
        synchronized (PREPARED) {
            PREPARED.clear();
        }
    }
}
