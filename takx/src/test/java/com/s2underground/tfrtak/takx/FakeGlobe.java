package com.s2underground.tfrtak.takx;

import com.s2underground.tfrtak.takx.Fakes.Fake;

import gov.nasa.worldwind.SceneController;
import gov.nasa.worldwind.View;
import gov.nasa.worldwind.event.SelectEvent;
import gov.nasa.worldwind.event.SelectListener;
import gov.nasa.worldwind.geom.Angle;
import gov.nasa.worldwind.geom.Position;
import gov.nasa.worldwind.geom.Sector;
import gov.nasa.worldwind.geom.Vec4;
import gov.nasa.worldwind.globes.Globe;
import gov.nasa.worldwind.layers.Layer;
import gov.nasa.worldwind.pick.PickedObject;
import gov.nasa.worldwind.pick.PickedObjectList;
import gov.nasa.worldwind.render.DrawContext;
import gov.tak.api.maps.coords.GeoPoint;
import gov.takx.api.globe.IGlobeDelegate;
import gov.takx.api.globe.IWorldWindowGL;
import gov.takx.api.layer.IRaptorLayer;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A stand-in for the TAK-X globe: TAK-X's own globe interface over
 * WorldWind's window, view, globe and draw context, with a flat projection
 * (longitude and latitude times {@link #scale} pixels) and a visible area
 * the test sets. Records the layers on it and the click listeners.
 */
final class FakeGlobe {

    final Fake globe = new Fake();
    final Fake window = new Fake();
    final Fake view = new Fake();
    final Fake draw = new Fake();

    /** The layers on the globe now, bottom first. */
    final List<Layer> layers = new ArrayList<>();
    final List<SelectListener> listeners = new ArrayList<>();
    private final Map<IRaptorLayer, Layer> raptors = new IdentityHashMap<>();

    /** Screen pixels per degree. */
    volatile double scale = 100;
    volatile double eyeLat = 38.85, eyeLon = -77.04, eyeAlt = 50_000;
    /** What WorldWind last drew; null: nothing drawn yet. */
    volatile Sector visible = Sector.fromDegrees(38.0, 40.0, -78.5, -75.5);

    final IGlobeDelegate delegate;
    final IWorldWindowGL worldWindow;

    private static Function<Object[], Object> f(Function<Object[], Object> fn) {
        return fn;
    }

    FakeGlobe() {
        Globe flat = Fakes.of(Globe.class, new Fake().answer("computePointFromPosition",
                f(a -> {
                    Position p = (Position) a[0];
                    return new Vec4(p.getLongitude().degrees, p.getLatitude().degrees, 0);
                })));
        view.answer("getGlobe", flat)
                .answer("project", f(a -> {
                    Vec4 v = (Vec4) a[0];
                    return new Vec4(v.x * scale, v.y * scale, 0);
                }))
                .answer("getCurrentEyePosition", f(a -> Position.fromDegrees(eyeLat, eyeLon,
                        eyeAlt)))
                .answer("getHeading", Angle.ZERO)
                .answer("getPitch", Angle.ZERO)
                .answer("getViewport", new Rectangle(0, 0, 1000, 700))
                .answer("getCurrentEyePoint", f(a -> new Vec4(0, 0, eyeAlt)))
                .answer("getCenterPoint", new Vec4(0, 0, 0))
                .answer("computePixelSizeAtDistance", f(a -> (Double) a[0] / 1000));
        draw.answer("getVisibleSector", f(a -> visible));
        SceneController scene = Fakes.of(SceneController.class, new Fake()
                .answer("getDrawContext", Fakes.of(DrawContext.class, draw)));
        window.answer("getView", Fakes.of(View.class, view))
                .answer("getSceneController", scene)
                .answer("addSelectListener", f(a -> {
                    listeners.add((SelectListener) a[0]);
                    return null;
                }))
                .answer("removeSelectListener", f(a -> {
                    listeners.remove(a[0]);
                    return null;
                }));
        worldWindow = Fakes.of(IWorldWindowGL.class, window);
        globe.answer("getWorldWindow", worldWindow)
                .answer("addLayer", f(a -> {
                    Layer l = (Layer) a[0];
                    layers.add(l);
                    IRaptorLayer r = Fakes.of(IRaptorLayer.class, new Fake()
                            .answer("getName", l.getName()));
                    raptors.put(r, l);
                    return r;
                }))
                .answer("removeLayer", f(a -> {
                    layers.remove(raptors.remove(a[0]));
                    return null;
                }))
                .answer("getCenterLocation", f(a -> new GeoPoint(eyeLat, eyeLon)));
        delegate = Fakes.of(IGlobeDelegate.class, globe);
    }

    /** A click as WorldWind reports it, with {@code top} under the mouse. */
    SelectEvent click(String action, Object top) {
        PickedObjectList picked = new PickedObjectList();
        if (top != null) {
            PickedObject o = new PickedObject(1, top);
            o.setOnTop();
            picked.add(o);
        }
        return new SelectEvent(worldWindow, action, new Point(500, 350), picked);
    }

    /** Hands a click to every listener, as WorldWind does. */
    SelectEvent fire(String action, Object top) {
        SelectEvent e = click(action, top);
        for (SelectListener l : new ArrayList<>(listeners))
            l.selected(e);
        return e;
    }

    List<String> layerNames() {
        List<String> out = new ArrayList<>();
        for (Layer l : layers)
            out.add(l.getName());
        return out;
    }
}
