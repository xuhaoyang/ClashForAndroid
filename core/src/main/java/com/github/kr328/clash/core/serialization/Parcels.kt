package com.github.kr328.clash.core.serialization

import android.os.Parcel
import com.github.kr328.clash.core.utils.Log
import kotlinx.serialization.*
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractDecoder
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule
import java.lang.IllegalArgumentException
import java.lang.NullPointerException

object Parcels {
    val serializersModule: SerializersModule = EmptySerializersModule()

    fun <T> dump(serializer: SerializationStrategy<T>, obj: T, parcel: Parcel) {
        val encoder = ParcelsEncoder(parcel)
        encoder.encodeSerializableValue(serializer, obj)
    }

    fun <T> load(deserializer: DeserializationStrategy<T>, parcel: Parcel): T {
        val decoder = ParcelsDecoder(parcel)
        return decoder.decodeSerializableValue(deserializer)
    }

    private class ParcelsEncoder(private val parcel: Parcel) : AbstractEncoder() {
        override val serializersModule: SerializersModule
            get() = EmptySerializersModule()

        override fun beginCollection(
            descriptor: SerialDescriptor,
            collectionSize: Int
        ): CompositeEncoder {
            encodeInt(collectionSize)
            return this
        }

        override fun encodeBoolean(value: Boolean) =
            parcel.writeByte(if (value) 1 else 0)
        override fun encodeByte(value: Byte) =
            parcel.writeByte(value)
        override fun encodeChar(value: Char) =
            parcel.writeInt(value.code)
        override fun encodeDouble(value: Double) =
            parcel.writeDouble(value)
        override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) =
            parcel.writeInt(index)
        override fun encodeFloat(value: Float) =
            parcel.writeFloat(value)
        override fun encodeInt(value: Int) =
            parcel.writeInt(value)
        override fun encodeLong(value: Long) =
            parcel.writeLong(value)
        override fun encodeNotNullMark() =
            encodeBoolean(true)
        override fun encodeNull() =
            encodeBoolean(false)
        override fun encodeShort(value: Short) =
            parcel.writeInt(value.toInt())
        override fun encodeString(value: String) =
            parcel.writeString(value)

        override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder = this
        override fun endStructure(descriptor: SerialDescriptor) {}
    }

    private class ParcelsDecoder(private val parcel: Parcel) : AbstractDecoder() {
        private var elementIndex = 0

        override val serializersModule: SerializersModule
            get() = EmptySerializersModule()

        override fun decodeElementIndex(descriptor: SerialDescriptor): Int {
            if (elementIndex == descriptor.elementsCount) return CompositeDecoder.DECODE_DONE
            return elementIndex++
        }

        override fun decodeCollectionSize(descriptor: SerialDescriptor): Int =
            decodeInt()

        override fun decodeBoolean(): Boolean =
            parcel.readByte() != 0.toByte()
        override fun decodeByte(): Byte =
            parcel.readByte()
        override fun decodeChar(): Char =
            parcel.readInt().toChar()
        override fun decodeDouble(): Double =
            parcel.readDouble()
        override fun decodeEnum(enumDescriptor: SerialDescriptor): Int =
            parcel.readInt()
        override fun decodeFloat(): Float =
            parcel.readFloat()
        override fun decodeInt(): Int =
            parcel.readInt()
        override fun decodeLong(): Long =
            parcel.readLong()
        override fun decodeNotNullMark(): Boolean =
            decodeBoolean()
        override fun decodeNull(): Nothing? = null
        override fun decodeShort(): Short =
            parcel.readInt().toShort()
        override fun decodeString(): String =
            parcel.readString() ?: throw NullPointerException("String null")

        override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder {
            elementIndex = 0
            return this
        }

        override fun endStructure(descriptor: SerialDescriptor) {}
    }
}
