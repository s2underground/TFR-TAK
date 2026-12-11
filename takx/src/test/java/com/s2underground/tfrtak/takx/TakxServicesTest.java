package com.s2underground.tfrtak.takx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.s2underground.tfrtak.takx.Fakes.Fake;

import gov.tak.api.location.ILocationProviderManager;
import gov.tak.api.maps.coords.GeoPoint;
import gov.tak.api.maps.coords.GeoPointMetaData;
import gov.takx.api.notification.INotificationService;
import gov.takx.api.notification.Notification;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.junit.Test;

/** TAK-X's notifications and position as the core's ports. */
public class TakxServicesTest {

    private final List<String> fallback = new ArrayList<>();

    @Test
    public void redAlertsAreErrorsAndYellowOnesWarnings() {
        Fake service = new Fake();
        TakxNotifier n = new TakxNotifier(Fakes.of(INotificationService.class, service),
                fallback::add);
        n.post(1, true, "NATIONAL: NATIONWIDE GROUND STOP",
                "FAA Command Center advisory 120 · planned to 0400Z");
        n.post(2, false, "New TFR near you", "");
        n.post(3, false, "KDCA: closed", null);

        List<Fakes.Call> shown = service.calls("show");
        assertEquals(3, shown.size());
        Notification red = (Notification) shown.get(0).args[0];
        assertEquals(Notification.Type.Error, red.type());
        assertEquals("NATIONAL: NATIONWIDE GROUND STOP - FAA Command Center advisory 120"
                + " · planned to 0400Z", red.message());
        assertTrue("kept in TAK-X's notification list", red.logged());
        Notification yellow = (Notification) shown.get(1).args[0];
        assertEquals(Notification.Type.Warning, yellow.type());
        assertEquals("New TFR near you", yellow.message());
        assertEquals("KDCA: closed", ((Notification) shown.get(2).args[0]).message());
        assertTrue(fallback.isEmpty());
    }

    @Test
    public void withoutTheServiceAlertsGoUnderThePane() {
        new TakxNotifier(null, fallback::add).post(1, true, "A", "b");
        Fake failing = new Fake().answer("show", (Function<Object[], Object>) a -> {
            throw new IllegalStateException("not now");
        });
        new TakxNotifier(Fakes.of(INotificationService.class, failing), fallback::add)
                .post(2, false, "C", "d");
        assertEquals(List.of("A - b", "C - d"), fallback);
    }

    private static TakxPosition position(Object answer) {
        return new TakxPosition(Fakes.of(ILocationProviderManager.class,
                new Fake().answer("getCurrentLocation", answer)));
    }

    @Test
    public void yourPositionComesFromTakx() {
        LatLon p = position(new GeoPointMetaData(new GeoPoint(38.8512, -77.0402))).self();
        assertEquals(38.8512, p.lat, 1e-9);
        assertEquals(-77.0402, p.lon, 1e-9);
    }

    @Test
    public void noPositionWhenTakxHasNone() {
        assertNull(new TakxPosition(null).self());
        assertNull(position(null).self());
        assertNull("TAK-X's 0, 0 before any fix",
                position(new GeoPointMetaData(new GeoPoint(0, 0))).self());
        assertNull(position(new GeoPointMetaData()).self());
        assertNull(position((Function<Object[], Object>) a -> {
            throw new IllegalStateException("no provider");
        }).self());
    }
}
