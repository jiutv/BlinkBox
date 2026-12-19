// SPDX-License-Identifier: GPL-3.0-only
// 移植自 N3urda/hongguoTV 的 MediaCrypto.kt（源自 drpys 22261ad），用于红果 CENC MP4 解密。
package xyz.doikki.videoplayer.exo;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class CencMp4Crypto {

    private CencMp4Crypto() {
    }

    static final class Sample {
        final long start;
        final long end;
        final byte[] iv;
        final long encryptedOffset;

        Sample(long start, long end, byte[] iv, long encryptedOffset) {
            this.start = start;
            this.end = end;
            this.iv = iv;
            this.encryptedOffset = encryptedOffset;
        }
    }

    static final class Prepared {
        final byte[] header;
        final List<Sample> samples;

        Prepared(byte[] header, List<Sample> samples) {
            this.header = header;
            this.samples = samples;
        }
    }

    private static final class Box {
        final int start;
        final int end;
        final int body;
        final String type;

        Box(int start, int end, int body, String type) {
            this.start = start;
            this.end = end;
            this.body = body;
            this.type = type;
        }
    }

    private static int u(byte b) {
        return b & 255;
    }

    private static int i32(byte[] d, int at) {
        return ((d[at] & 255) << 24)
                | ((d[at + 1] & 255) << 16)
                | ((d[at + 2] & 255) << 8)
                | (d[at + 3] & 255);
    }

    private static long u32(byte[] d, int at) {
        return i32(d, at) & 0xffffffffL;
    }

    private static long i64(byte[] d, int at) {
        return ((long) (d[at] & 255) << 56)
                | ((long) (d[at + 1] & 255) << 48)
                | ((long) (d[at + 2] & 255) << 40)
                | ((long) (d[at + 3] & 255) << 32)
                | ((long) (d[at + 4] & 255) << 24)
                | ((long) (d[at + 5] & 255) << 16)
                | ((long) (d[at + 6] & 255) << 8)
                | (long) (d[at + 7] & 255);
    }

    private static String ascii(byte[] d, int at, int len) {
        return new String(d, at, len, StandardCharsets.US_ASCII);
    }

    private static Box box(byte[] data, int at) {
        return box(data, at, data.length);
    }

    private static Box box(byte[] data, int at, int limit) {
        if (at < 0 || at + 8 > limit) return null;
        long size = u32(data, at);
        int header = 8;
        if (size == 1L) {
            if (at + 16 > limit) return null;
            size = i64(data, at + 8);
            header = 16;
        }
        if (size == 0L) size = (long) (limit - at);
        if (size < header || size > (long) (limit - at)) return null;
        return new Box(at, at + (int) size, at + header, ascii(data, at + 4, 4));
    }

    private static Box find(byte[] data, String type, int start, int limit) {
        byte t0 = (byte) type.charAt(0);
        byte t1 = (byte) type.charAt(1);
        byte t2 = (byte) type.charAt(2);
        byte t3 = (byte) type.charAt(3);
        for (int at = start; at <= limit - 8; at++) {
            if (data[at + 4] == t0 && data[at + 5] == t1
                    && data[at + 6] == t2 && data[at + 7] == t3) {
                Box b = box(data, at, limit);
                if (b != null && b.type.equals(type)) return b;
            }
        }
        return null;
    }

    static int headerEnd(byte[] first, long total) throws IOException {
        if (first.length < 16 || !ascii(first, 4, 4).equals("ftyp")) {
            throw new IOException("不支持的视频容器");
        }
        long ftyp = u32(first, 0);
        if (ftyp < 8 || ftyp + 8 > first.length
                || !ascii(first, (int) ftyp + 4, 4).equals("moov")) {
            throw new IOException("视频索引不在文件开头");
        }
        long size = u32(first, (int) ftyp);
        long end = ftyp + size;
        if (size < 8 || end > total || end > 8L * 1024 * 1024) {
            throw new IOException("视频索引大小异常");
        }
        return (int) end;
    }

    static Prepared prepare(byte[] data, byte[] key) throws IOException {
        if (key == null) {
            return new Prepared(data.clone(), Collections.<Sample>emptyList());
        }
        Box moov = box(data, (int) u32(data, 0));
        if (moov == null || !moov.type.equals("moov")) {
            throw new IOException("视频索引不完整");
        }
        List<Sample> samples = new ArrayList<>();
        byte[] header = data.clone();
        int cursor = moov.body;
        while (cursor < moov.end) {
            Box track = box(data, cursor, moov.end);
            if (track == null) throw new IOException("视频轨道格式异常");
            cursor = track.end;
            if (!track.type.equals("trak")) continue;
            Box stbl = find(data, "stbl", track.body, track.end);
            if (stbl == null) continue;
            Box saiz = find(data, "saiz", stbl.body, stbl.end);
            if (saiz == null) continue;
            Box saio = find(data, "saio", stbl.body, stbl.end);
            if (saio == null) throw new IOException("视频加密索引缺失");
            Box stsz = find(data, "stsz", stbl.body, stbl.end);
            if (stsz == null) throw new IOException("样本索引缺失");
            Box stsc = find(data, "stsc", stbl.body, stbl.end);
            if (stsc == null) throw new IOException("块索引缺失");
            Box chunks = find(data, "stco", stbl.body, stbl.end);
            if (chunks == null) chunks = find(data, "co64", stbl.body, stbl.end);
            if (chunks == null) throw new IOException("块偏移缺失");
            if (saiz.body + 4 > saiz.end || saio.body + 4 > saio.end
                    || stsz.body + 8 > stsz.end || stsc.body + 8 > stsc.end
                    || chunks.body + 8 > chunks.end) {
                throw new IOException("视频索引截断");
            }

            int n = count(data, stsz.body + 8, stsz.end);
            long defaultSize = u32(data, stsz.body + 4);
            if (defaultSize == 0L && stsz.body + 12 + (long) n * 4 > stsz.end) {
                throw new IOException("样本索引截断");
            }
            long[] sizes = new long[n];
            for (int i = 0; i < n; i++) {
                sizes[i] = defaultSize > 0 ? defaultSize : u32(data, stsz.body + 12 + i * 4);
            }

            int chunkCount = count(data, chunks.body + 4, chunks.end);
            int width = chunks.type.equals("co64") ? 8 : 4;
            if (chunks.body + 8 + (long) chunkCount * width > chunks.end) {
                throw new IOException("块偏移截断");
            }
            long[] offsets = new long[chunkCount];
            for (int i = 0; i < chunkCount; i++) {
                offsets[i] = width == 8
                        ? i64(data, chunks.body + 8 + i * width)
                        : u32(data, chunks.body + 8 + i * width);
            }

            int entryCount = count(data, stsc.body + 4, stsc.end);
            if (stsc.body + 8 + (long) entryCount * 12 > stsc.end || entryCount == 0) {
                throw new IOException("块索引截断");
            }
            long[] entryFirst = new long[entryCount];
            long[] entrySamples = new long[entryCount];
            for (int i = 0; i < entryCount; i++) {
                entryFirst[i] = u32(data, stsc.body + 8 + i * 12);
                entrySamples[i] = u32(data, stsc.body + 12 + i * 12);
            }

            // ISO BMFF auxiliary-info flags may insert an eight-byte type/parameter pair.
            int sizeBase = saiz.body + 4 + ((i32(data, saiz.body) & 1) != 0 ? 8 : 0);
            if (sizeBase + 5 > saiz.end) throw new IOException("辅助索引截断");
            int auxDefault = u(data[sizeBase]);
            int auxCount = count(data, sizeBase + 1, saiz.end);
            if (auxCount != n || (auxDefault == 0 && sizeBase + 5 + n > saiz.end)) {
                throw new IOException("辅助索引数量不一致");
            }
            int[] auxSizes = new int[n];
            for (int i = 0; i < n; i++) {
                auxSizes[i] = auxDefault > 0 ? auxDefault : u(data[sizeBase + 5 + i]);
            }

            int offsetBase = saio.body + 4 + ((i32(data, saio.body) & 1) != 0 ? 8 : 0);
            int offsetWidth = u(data[saio.body]) == 1 ? 8 : 4;
            if (count(data, offsetBase, saio.end) != 1 || offsetBase + 4 + offsetWidth > saio.end) {
                throw new IOException("不支持的辅助索引布局");
            }
            long aux = offsetWidth == 8 ? i64(data, offsetBase + 4) : u32(data, offsetBase + 4);
            long auxTotal = 0;
            for (int auxSize : auxSizes) auxTotal += auxSize;
            long auxEnd = aux + auxTotal;
            if (aux < 0 || auxEnd > data.length) throw new IOException("辅助数据超出索引范围");

            int sampleIndex = 0;
            int entry = 0;
            for (int chunk = 0; chunk < offsets.length; chunk++) {
                while (entry + 1 < entryFirst.length && entryFirst[entry + 1] <= chunk + 1L) {
                    entry++;
                }
                long samplesInChunk = entrySamples[entry];
                if (samplesInChunk > n - sampleIndex || entryFirst[entry] > chunk + 1L) {
                    throw new IOException("样本与块数量不一致");
                }
                long position = offsets[chunk];
                for (int j = 0; j < (int) samplesInChunk; j++) {
                    long length = sizes[sampleIndex];
                    int auxSize = auxSizes[sampleIndex];
                    if (position < 0 || length <= 0 || position > Long.MAX_VALUE - length
                            || auxSize < 8) {
                        throw new IOException("样本索引异常");
                    }
                    int auxAt = (int) aux;
                    byte[] iv = new byte[16];
                    System.arraycopy(data, auxAt, iv, 0, 8);
                    if (auxSize == 8) {
                        samples.add(new Sample(position, position + length, iv, 0));
                    } else {
                        if (auxSize < 10) throw new IOException("不支持的加密样本格式");
                        int subs = (u(data[auxAt + 8]) << 8) | u(data[auxAt + 9]);
                        if (auxSize != 10 + subs * 6) throw new IOException("加密子样本索引异常");
                        long offset = position;
                        long encrypted = 0;
                        for (int sub = 0; sub < subs; sub++) {
                            int at = auxAt + 10 + sub * 6;
                            int clear = (u(data[at]) << 8) | u(data[at + 1]);
                            long size = u32(data, at + 2);
                            offset += clear;
                            if (offset + size > position + length) {
                                throw new IOException("加密子样本越界");
                            }
                            if (size > 0) {
                                samples.add(new Sample(offset, offset + size, iv, encrypted));
                            }
                            encrypted += size;
                            offset += size;
                        }
                        if (offset != position + length) throw new IOException("加密子样本长度异常");
                    }
                    position += length;
                    aux += auxSize;
                    sampleIndex++;
                }
            }
            if (sampleIndex != n) throw new IOException("视频样本不完整");

            // Preserve the original codec from frma (AVC and HEVC), not a hardcoded HEVC tag.
            int at = stbl.body;
            while (at + 8 <= stbl.end) {
                Box sinf = find(data, "sinf", at, stbl.end);
                if (sinf == null) break;
                Box frma = find(data, "frma", sinf.body, sinf.end);
                if (frma == null) throw new IOException("原始编码格式缺失");
                if (frma.body + 4 > frma.end) throw new IOException("原始编码格式无效");
                byte[] original = Arrays.copyOfRange(data, frma.body, frma.body + 4);
                int entryAt = sinf.start - 1;
                while (entryAt >= stbl.body) {
                    String type = ascii(data, entryAt, 4);
                    if (type.equals("encv") || type.equals("enca")) {
                        System.arraycopy(original, 0, header, entryAt, 4);
                        break;
                    }
                    entryAt--;
                }
                header[sinf.start + 4] = (byte) 'f';
                header[sinf.start + 5] = (byte) 'r';
                header[sinf.start + 6] = (byte) 'e';
                header[sinf.start + 7] = (byte) 'e';
                Arrays.fill(header, sinf.body, sinf.end, (byte) 0);
                at = sinf.end;
            }
        }
        if (samples.isEmpty()) throw new IOException("视频加密索引不可用");
        Collections.sort(samples, new Comparator<Sample>() {
            @Override
            public int compare(Sample a, Sample b) {
                return Long.compare(a.start, b.start);
            }
        });
        for (int i = 0; i + 1 < samples.size(); i++) {
            if (samples.get(i).end > samples.get(i + 1).start) {
                throw new IOException("视频样本重叠");
            }
        }
        return new Prepared(header, samples);
    }

    static byte[] decrypt(byte[] data, long start, byte[] key, Prepared prepared) throws IOException {
        byte[] result = data.clone();
        long end = start + data.length;
        if (start < prepared.header.length) {
            int length = (int) Math.min(end, (long) prepared.header.length) - (int) start;
            if (length > 0) {
                System.arraycopy(prepared.header, (int) start, result, 0, length);
            }
        }
        if (key == null) return result;
        List<Sample> samples = prepared.samples;
        int low = 0;
        int high = samples.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (samples.get(middle).end <= start) low = middle + 1;
            else high = middle;
        }
        BigInteger max = BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE);
        for (int i = low; i < samples.size(); i++) {
            Sample sample = samples.get(i);
            if (sample.start >= end) break;
            long begin = Math.max(start, sample.start);
            long stop = Math.min(end, sample.end);
            if (begin >= stop) continue;
            long relative = begin - sample.start + sample.encryptedOffset;
            int skip = (int) (relative % 16);
            BigInteger counter = new BigInteger(1, sample.iv)
                    .add(BigInteger.valueOf(relative / 16))
                    .and(max);
            byte[] counterBytes = counter.toByteArray();
            byte[] iv = new byte[16];
            int copy = Math.min(16, counterBytes.length);
            System.arraycopy(counterBytes, counterBytes.length - copy, iv, 16 - copy, copy);
            int dataLen = (int) (stop - begin);
            byte[] input = new byte[skip + dataLen];
            System.arraycopy(result, (int) (begin - start), input, skip, dataLen);
            byte[] decrypted = aesCtr(key, iv, input);
            System.arraycopy(decrypted, skip, result, (int) (begin - start), dataLen);
        }
        return result;
    }

    private static byte[] aesCtr(byte[] key, byte[] iv, byte[] data) throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(data);
        } catch (Exception e) {
            throw new IOException("视频解密失败", e);
        }
    }

    private static int count(byte[] data, int at, int limit) throws IOException {
        if (at + 4 > limit) throw new IOException("索引越界");
        long value = u32(data, at);
        if (value > 200000) throw new IOException("索引数量过大");
        return (int) value;
    }
}
