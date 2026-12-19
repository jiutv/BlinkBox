package xyz.doikki.videoplayer.exo;

import android.net.Uri;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.upstream.BaseDataSource;
import com.google.android.exoplayer2.upstream.DataSpec;

import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 红果 CENC（cenc-aes-ctr）加密 MP4 数据源：按 Range 分块拉取并实时解密后交给 ExoPlayer。
 * 只用于已通过 CencMp4Registry 登记过内容密钥的地址。
 */
public final class CencMp4DataSource extends BaseDataSource {

    private static final String VIDEO_UA =
            "com.phoenix.read/71332 (Linux; U; Android 16; zh_CN; 25053RT47C; "
                    + "Build/BP2A.250605.031.A3; Cronet/TTNetVersion:04657795 2026-01-23 "
                    + "QuicVersion:c67e9834 2025-09-08)";
    private static final String REFERER = "https://novel.snssdk.com/";
    private static final int INITIAL_HEADER_BYTES = 256 * 1024;
    private static final int CHUNK_BYTES = 512 * 1024;
    private static final Pattern RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");

    private final OkHttpClient client;
    private final String url;
    private final byte[] key;
    private Uri uri;
    private long total = -1;
    private CencMp4Crypto.Prepared prepared;
    private long position;
    private long remaining;
    private byte[] buffer;
    private int bufferOffset;
    private int bufferLength;
    private boolean opened;

    public CencMp4DataSource(OkHttpClient client, String url, byte[] key) {
        super(true);
        this.client = client;
        this.url = url;
        this.key = key;
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        transferInitializing(dataSpec);
        uri = dataSpec.uri;
        buffer = null;
        bufferOffset = 0;
        bufferLength = 0;
        if (total < 0 || prepared == null) {
            ensurePrepared();
        }
        android.util.Log.i("Tvbox-runtime", "echo-cenc-open pos=" + dataSpec.position
                + ", total=" + total + ", samples=" + prepared.samples.size());
        position = dataSpec.position;
        if (position > total) {
            throw new IOException("读取位置超出视频长度");
        }
        remaining = dataSpec.length == C.LENGTH_UNSET
                ? total - position
                : Math.min(dataSpec.length, total - position);
        opened = true;
        transferStarted(dataSpec);
        return remaining;
    }

    private void ensurePrepared() throws IOException {
        CencMp4Registry.CachedPrepared cached = CencMp4Registry.cachedPrepared(url);
        if (cached != null && cached.total > 0) {
            prepared = cached.prepared;
            total = cached.total;
            return;
        }
        byte[] header = fetch(0, INITIAL_HEADER_BYTES - 1);
        int headerEnd = CencMp4Crypto.headerEnd(header, total);
        if (headerEnd > header.length) {
            header = fetch(0, headerEnd - 1);
            if (header.length < headerEnd) throw new IOException("视频索引不完整");
        }
        if (header.length > headerEnd) {
            header = Arrays.copyOf(header, headerEnd);
        }
        prepared = CencMp4Crypto.prepare(header, key);
        CencMp4Registry.cachePrepared(url, prepared, total);
    }

    @Override
    public int read(byte[] target, int offset, int length) throws IOException {
        if (length == 0) return 0;
        if (remaining == 0) return C.RESULT_END_OF_INPUT;
        int wanted = (int) Math.min(length, remaining);
        int read = 0;
        while (read < wanted) {
            if (buffer == null || bufferOffset >= bufferLength) {
                // 跨分块读取时 position 尚未在本方法末尾累加，必须带上本次已读偏移
                if (!fillBuffer(position + read)) {
                    break;
                }
            }
            int take = Math.min(bufferLength - bufferOffset, wanted - read);
            System.arraycopy(buffer, bufferOffset, target, offset + read, take);
            bufferOffset += take;
            read += take;
        }
        if (read == 0) return C.RESULT_END_OF_INPUT;
        position += read;
        remaining -= read;
        bytesTransferred(read);
        return read;
    }

    private boolean fillBuffer(long start) throws IOException {
        long left = total - start;
        if (left <= 0) return false;
        int chunk = (int) Math.min((long) CHUNK_BYTES, left);
        byte[] raw = fetch(start, start + chunk - 1);
        if (raw.length == 0) return false;
        buffer = CencMp4Crypto.decrypt(raw, start, key, prepared);
        bufferOffset = 0;
        bufferLength = buffer.length;
        return true;
    }

    private byte[] fetch(long start, long end) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", VIDEO_UA)
                .header("Referer", REFERER)
                .header("Range", "bytes=" + start + "-" + end)
                .header("Accept-Encoding", "identity")
                .build();
        Response response = null;
        try {
            response = client.newCall(request).execute();
            int code = response.code();
            if (code != 206) {
                throw new IOException("视频服务器不支持分段读取（HTTP " + code + "）");
            }
            String contentRange = response.header("Content-Range");
            if (contentRange == null) throw new IOException("视频分段响应异常");
            Matcher matcher = RANGE.matcher(contentRange);
            if (!matcher.matches()) throw new IOException("视频分段响应异常");
            long begin = Long.parseLong(matcher.group(1));
            long finish = Long.parseLong(matcher.group(2));
            long full = Long.parseLong(matcher.group(3));
            long last = Math.min(end, full - 1);
            if (begin != start || finish != last || full <= start) {
                throw new IOException("视频分段范围不匹配");
            }
            if (total > 0 && full != total) throw new IOException("视频资源已变化，请重试");
            ResponseBody body = response.body();
            if (body == null) throw new IOException("视频分段为空");
            byte[] bytes = body.bytes();
            int expected = (int) (finish - begin + 1);
            if (bytes.length < expected) throw new EOFException("视频分段意外结束");
            total = full;
            return bytes.length > expected ? Arrays.copyOf(bytes, expected) : bytes;
        } finally {
            if (response != null) response.close();
        }
    }

    @Override
    public Uri getUri() {
        return uri;
    }

    @Override
    public void close() {
        buffer = null;
        bufferOffset = 0;
        bufferLength = 0;
        uri = null;
        if (opened) {
            opened = false;
            transferEnded();
        }
    }
}
