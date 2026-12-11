package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The permanent airspace layers as the map and the Map layers page see them. */
public final class AirspaceSnapshot {

    /** One layer's switch and download state. */
    public static final class Status {
        public final boolean on;
        /** Areas held. */
        public final int count;
        /** When the copy held was downloaded (0 = never). */
        public final long okMs;
        /** The last failure, or null. */
        public final String error;
        /** A hint such as "zoom in to see", or null. */
        public final String note;

        Status(boolean on, int count, long okMs, String error, String note) {
            this.on = on;
            this.count = count;
            this.okMs = okMs;
            this.error = error;
            this.note = note;
        }
    }

    public final long nowMs;
    public final Map<AirLayer, Status> status;
    /** Areas of the layers that are on. */
    public final Map<AirLayer, List<AirFeature>> features;

    public AirspaceSnapshot(long nowMs, Map<AirLayer, Status> status,
            Map<AirLayer, List<AirFeature>> features) {
        this.nowMs = nowMs;
        this.status = Collections.unmodifiableMap(status);
        this.features = Collections.unmodifiableMap(features);
    }

    public AirFeature find(String uid) {
        for (List<AirFeature> l : features.values()) {
            for (AirFeature f : l) {
                if (f.uid.equals(uid)) {
                    return f;
                }
            }
        }
        return null;
    }
}
