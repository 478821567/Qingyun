// SPDX-License-Identifier: GPL-3.0-only
// 由 scripts/split-signer.py 从同目录 Signer.kt 自动拆出的协议编解码原语。
// 请勿手工修改：workflow 每次同步上游后都会重新生成本文件。
package com.myhongguo.android.source.myline.playback

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object SignerCodec {
    fun varint(value: Long): ByteArray {
        var n = value
        return ByteArrayOutputStream()
            .apply {
                while (n > 127) {
                    write(((n and 127) or 128).toInt())
                    n = n ushr 7
                }
                write(n.toInt())
            }
            .toByteArray()
    }

    data class Field(val tag: Int, val value: Any, val type: String = "string")

    fun f(tag: Int, value: Any, type: String = "string") = Field(tag, value, type)

    @Suppress("NestedBlockDepth")
    fun proto(vararg fields: Field): ByteArray =
        ByteArrayOutputStream()
            .apply {
                for ((tag, value, type) in fields) {
                    when (type) {
                        "sint" -> {
                            val n = (value as Number).toLong()
                            write(varint(tag.toLong() shl 3))
                            write(varint(if (n < 0) -n * 2 - 1 else n * 2))
                        }
                        "float" -> {
                            write(varint((tag.toLong() shl 3) or 5))
                            write(
                                ByteBuffer.allocate(4)
                                    .order(ByteOrder.LITTLE_ENDIAN)
                                    .putFloat((value as Number).toFloat())
                                    .array()
                            )
                        }
                        else -> {
                            val bytes =
                                if (value is ByteArray) value else value.toString().toByteArray()
                            if (bytes.isNotEmpty()) {
                                write(varint((tag.toLong() shl 3) or 2))
                                write(varint(bytes.size.toLong()))
                                write(bytes)
                            }
                        }
                    }
                }
            }
            .toByteArray()

    fun getIv(initial: Int, data: ByteArray): Int {
        var value = initial
        for (i in data.indices) value =
            if (i and 1 == 0) (value ushr 4) xor value xor (value shl 6) xor data[i].u()
            else ((value ushr 7) xor value xor (data[i].u() or (value shl 12))).inv()
        return value
    }

    fun iv(query: ByteArray, body: ByteArray, ts: Int) =
        getIv(getIv(getIv(0x20230928, query), body), le32(ts))

    fun sumMd5(data: ByteArray): Int {
        var check = 0x20220420
        for (i in 0 until 12) {
            val temp = (check ushr (if (i and 1 == 0) 3 else 5)) xor check
            check =
                if (i and 1 == 0) data[i].u() xor (check shl 7)
                else (data[i].u() or (check shl 11)).inv()
            check = check xor temp
        }
        return (check or 4) xor 0x1000000
    }

    fun deviceProto(
        device: Map<String, String>,
        processNonce: String,
        processStarted: Long,
        identity: Map<String, String>? = null,
    ) =
        proto(
            f(1, 1, "sint"),
            f(2, 2, "sint"),
            f(3, "8662"),
            f(4, (identity ?: device).getValue("device_id")),
            f(5, processNonce),
            f(6, "!noperm!"),
            f(7, -888888, "sint"),
            f(8, -888888, "sint"),
            f(9, 3, "sint"),
            f(10, -888888, "sint"),
            f(11, "!notset!"),
            f(12, "Asia/Shanghai,8"),
            f(13, "zh_CN"),
            f(14, 4, "sint"),
            f(16, 0f, "float"),
            f(17, 0f, "float"),
            f(18, 0f, "float"),
            f(19, 0f, "float"),
            f(20, 0f, "float"),
            f(21, 0f, "float"),
            f(22, (identity ?: device).getValue("os_version")),
            f(23, 41, "sint"),
            f(24, (identity ?: device).getValue("os_api").toInt(), "sint"),
            f(25, processStarted, "sint"),
            f(26, processStarted, "sint"),
            f(27, processStarted, "sint"),
            f(28, processStarted, "sint"),
            f(29, -1, "sint"),
            f(30, (identity ?: device).getValue("device_type")),
            f(31, (identity ?: device).getValue("device_brand")),
            f(32, (identity ?: device).getValue("device_type")),
            f(33, (identity ?: device).getValue("device_type")),
            f(34, (identity ?: device).getValue("device_brand")),
            f(35, (identity ?: device).getValue("device_brand")),
            f(36, (identity ?: device).getValue("device_brand")),
            f(38, 31, "sint"),
        )

    fun xmxor(data: ByteArray, key: ByteArray): ByteArray {
        val encoded = IntArray(data.size)
        for (i in data.indices) {
            val at = (i * 4) and 28
            val d0 = key[at].u()
            val d1 = key[at + 1].u()
            val v = data[i].u()
            var d2 = (((v shl 4) or (v ushr 4)) and 255) + d0
            d2 = d2.inv() xor d1
            d2 = (((d2 and 255) shl 3) or ((d2 and 255) ushr 5)) and 255
            d2 = (d2 + d1) and 255
            d2 = (d2 xor d0) and 255
            encoded[data.size - i - 1] = d2.inv() and 255
        }
        val last = encoded.last() xor encoded[encoded.size - 2]
        val first = encoded[0]
        encoded[0] = (last.inv() + first) and 255
        encoded[1] = ((encoded[0] xor encoded.last() xor 254) + encoded[1]) and 255
        encoded[2] =
            (encoded[2] +
                ((last - first) xor
                    (((encoded[1] shl 3) or (encoded[1] ushr 5)) and 255) xor
                    2)) and 255
        for (i in 0 until encoded.size - 4) {
            val temp =
                (((encoded[i + 2] shl 3) or (encoded[i + 2] ushr 5)) and 255) xor
                    encoded[i + 1] xor
                    (i + 3)
            encoded[i + 3] = (temp.inv() + encoded[i + 3]) and 255
        }
        encoded[encoded.size - 1] = encoded.last() xor encoded[encoded.size - 2]
        encoded[0] = ((encoded[0] xor encoded[1]) + encoded.drop(1).sum()) and 255
        return encoded.map { it.toByte() }.toByteArray()
    }
}
