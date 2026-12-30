package com.xtracr.realcamera.config.codec;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;

import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;

/**
 * Gson 2.8.9 cannot assign final record fields on Java 17. Read only the
 * annotated binding records through their canonical constructors so missing
 * members get the same primitive defaults and validation as on newer Gson.
 */
public final class BindingRecordReader implements JsonDeserializer<Record> {
    @Override
    public Record deserialize(JsonElement json, Type type, JsonDeserializationContext context) {
        var object = json.getAsJsonObject();
        Class<?> record = (Class<?>) type;
        RecordComponent[] fields = record.getRecordComponents();
        Class<?>[] signature = new Class<?>[fields.length];
        Object[] args = new Object[fields.length];
        for (int i = 0; i < fields.length; i++) {
            RecordComponent field = fields[i];
            signature[i] = field.getType();
            args[i] = context.deserialize(object.get(field.getName()), field.getGenericType());
            if (args[i] == null && signature[i].isPrimitive())
                args[i] = Array.get(Array.newInstance(signature[i], 1), 0);
        }
        try {
            var constructor = record.getDeclaredConstructor(signature);
            if (!constructor.trySetAccessible()) throw new JsonParseException("Inaccessible binding record " + type);
            return (Record) constructor.newInstance(args);
        } catch (ReflectiveOperationException exception) {
            throw new JsonParseException("Invalid binding record " + type, exception);
        }
    }
}
