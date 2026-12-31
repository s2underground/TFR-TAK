package com.atakmap.android.tfr.plugin.host;

import com.atakmap.android.tfr.plugin.core.NotamId;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.FaaClient;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.FeedMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.SeaWarnings;
import com.atakmap.android.tfr.plugin.core.notice.WeatherWarnings;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The plugin's recorded test data (app/src/test/resources/fixtures) served
 * as if it came from the FAA and gps-quality-daily, for trying a host
 * offline: the Nov 3, 2026 TFR list and details, the national airspace
 * status of the evening of Nov 13, 2026 and the GPS file of Nov 12, 2026.
 * The national status replays that evening as the plugin's session golden
 * does: the first look gets the 22:50Z files, every later one (the next
 * poll, or Refresh) the 23:00Z advisory list with the nationwide ground
 * stop and the airport file with the YUL ground stop. The FAA airspace
 * layers have no recorded pages yet, so they fail with a plain message. The
 * airspace notices are those of Dec 30 and 31, 2026 (many, such as the Cuba
 * prohibition, are still to come at the demo's time), but the UK's are made up.
 */
public final class DemoSources {

    /** When the recordings were made: show them at this time. */
    public static final String TFR_SET = "2026-11-03";
    public static final long START_MS = utc(2026, 11, 13, 22, 50);
    /** The day of the recorded advisory lists (UTC, yyyymmdd). */
    static final int NAS_DATE = 20261113;
    static final String NAS_DIR = "nas/2026-11-13/";
    static final String NOTICE_DIR = "notices/2026-12-30/";
    static final String FEED_DIR = "notices/2026-12-31/";
    static final String GPS_FILE = "gps/2026-11-12.json.gz";

    private final File fixtures;
    private final AtomicInteger airportCalls = new AtomicInteger(),
            listCalls = new AtomicInteger();

    /** {@code root} holds fixtures/ (the plugin's test resources folder). */
    public DemoSources(File root) throws FileNotFoundException {
        File f = new File(root, "fixtures");
        if (!new File(f, TFR_SET + "/list.json").isFile())
            throw new FileNotFoundException("no recorded data in " + f
                    + " (expected the plugin's app/src/test/resources)");
        this.fixtures = f;
    }

    public FaaClient faa() {
        return new FaaClient() {
            @Override
            public byte[] fetchList() throws IOException {
                return read(TFR_SET + "/list.json");
            }

            @Override
            public byte[] fetchDetail(String notamId) throws IOException {
                File f = file(TFR_SET + "/xml/detail_" + NotamId.fileKey(notamId) + ".xml");
                if (!f.isFile())
                    throw new FaaClient.HttpStatusException(404);
                return Files.readAllBytes(f.toPath());
            }
        };
    }

    public NasMonitor.Source nas() {
        return new NasMonitor.Source() {
            @Override
            public byte[] airportEvents() throws IOException {
                return read(NAS_DIR + (airportCalls.getAndIncrement() == 0
                        ? "airport-events.json" : "airport-events_2249Z.json"));
            }

            @Override
            public byte[] advisoryList(int date) throws IOException {
                // other days: the server's empty answer (none were recorded)
                if (date != NAS_DATE)
                    return read(NAS_DIR + "adv_list_empty_answer.html");
                return read(NAS_DIR + (listCalls.getAndIncrement() == 0 ? "adv_list.html"
                        : "adv_list_2300Z.html"));
            }

            @Override
            public byte[] advisoryText(int date, int number) throws IOException {
                String f = NAS_DIR + "adv/adv_" + number + ".html";
                return read(file(f).isFile() ? f : NAS_DIR + "no_advisory.html");
            }
        };
    }

    public AirspaceStore.Source airspace() {
        return new AirspaceStore.Source() {
            @Override
            public byte[] page(AirLayer.Source s, int offset) throws IOException {
                throw new IOException("no recorded FAA airspace pages yet");
            }

            @Override
            public byte[] box(AirLayer.Source s, double south, double west, double north,
                    double east, int offset) throws IOException {
                throw new IOException("no recorded FAA airspace pages yet");
            }
        };
    }

    public GpsMonitor.Source gps() {
        return new GpsMonitor.Source() {
            @Override
            public byte[] latest() throws IOException {
                return read(GPS_FILE);
            }
        };
    }

    /** Airspace notices, each source as recorded (see fixtures/notices). */
    public NoticeEngines.Sources notices() {
        return new NoticeEngines.Sources() {
            @Override
            public NoticeMonitor.Source documents(final Feed f) {
                return new NoticeMonitor.Source() {
                    @Override
                    public byte[] page() throws IOException {
                        return read(f == Feed.OVERSEAS ? NOTICE_DIR + "page.html"
                                : FEED_DIR + "easa/list.json");
                    }

                    @Override
                    public byte[] pdf(String path) throws IOException {
                        String name = path.substring(path.lastIndexOf('/') + 1);
                        return read(f == Feed.OVERSEAS
                                ? NOTICE_DIR + name.replaceAll("[ ()]", "_")
                                : FEED_DIR + "easa/" + name + ".pdf");
                    }
                };
            }

            @Override
            public FeedMonitor.Source files(final Feed f) {
                return new FeedMonitor.Source() {
                    @Override
                    public byte[] part(int part) throws IOException {
                        return read(FEED_DIR + (f == Feed.RANGES
                                ? "nga/mem" + SeaWarnings.PARTS[part] + ".txt"
                                : f == Feed.WEATHER
                                ? "weather/" + WeatherWarnings.PARTS[part] + ".json"
                                : f == Feed.UK ? "uk/PIB.xml" : "gps/schedule.pdf"));
                    }
                };
            }
        };
    }

    private File file(String path) {
        return new File(fixtures, path);
    }

    private byte[] read(String path) throws IOException {
        return Files.readAllBytes(file(path).toPath());
    }

    static long utc(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, mo - 1, d, h, mi);
        return c.getTimeInMillis();
    }
}
