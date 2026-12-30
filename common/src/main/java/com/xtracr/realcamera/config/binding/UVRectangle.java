package com.xtracr.realcamera.config.binding;

import com.google.gson.annotations.JsonAdapter;
import com.xtracr.realcamera.config.codec.BindingRecordReader;

@JsonAdapter(BindingRecordReader.class)
public record UVRectangle(float uMin, float vMin, float uMax, float vMax) {
    public boolean contains(float u, float v) {
        return u >= uMin && u <= uMax && v >= vMin && v <= vMax;
    }
}
