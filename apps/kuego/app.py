# v2026.12.31
import re

name = 'KueGo'
parts = ['place']
swift = ['openMap']
files = ['swift/Map.swift']
packages = [{'name': 'MapLibre', 'product': 'MapLibre', 'from': '6.10.0',
             'url': 'https://github.com/maplibre/maplibre-gl-native-distribution'}]
plist = {
    'NSLocationWhenInUseUsageDescription': 'To plan journeys from where you are, show what is near you, and tell you when to get off.',
    # A journey being followed goes on being followed with KueGo closed.
    'UIBackgroundModes': ['fetch', 'location'],
}
notices = 'Before your regular journeys, your stop and the last train home.'
saved = ['Regular', 'Place', 'Pt', 'Journey', 'Leg', 'Last', 'Kept', 'Stop']
queries = ['uber', 'bolt', 'freenow', 'gett', 'flixbus', 'waze']
background = ['''android.content.pm.PackageManager.known += mapOf(
            "com.ubercab" to "uber://",
            "ee.mtakso.client" to "bolt://",
            "taxi.android.client" to "freenow://",
            "com.gettaxi.android" to "gett://",
            "de.flixbus.app" to "flixbus://",
            "com.waze" to "waze://",
            "com.google.android.apps.maps" to "comgooglemaps://",
        )''']
# The map is drawn by MapLibre's own iPhone library, which only Swift can use.
skip = ['GoMap', 'GoSolid']
edits = {
    'MyTrips.kt': [
        # An iPhone wakes no app at a time of its choosing: it shows notices planned beforehand, KueGo open or not.
        instead('Bells.set', '''    fun set(context: Context) {
        channels(context)
        kue.base.Notices.unplan("bell") {
            val now = LocalDateTime.now(MyTrips.London)
            fun ms(at: LocalDateTime) = at.atZone(MyTrips.London).toInstant().toEpochMilli()
            fun notice(title: String, body: String, page: String) =
                NotificationCompat.Builder(context, "journeys")
                    .setContentTitle(title)
                    .setContentText(body)
                    .setContentIntent(open(context, page))
                    .build()
            val all = ArrayList<Triple<Long, String, Notification>>()
            for (r in MyTrips.regular) {
                var from = now
                for (n in 1..MOST) {
                    val at = Along.lookAt(r, from) ?: break
                    val said = notice("Time to look at the trains for " + r.name, "Tap to see how they are, and when to leave.", "regular:" + r.id)
                    all += Triple(ms(at), "bell|" + r.id + "|" + ms(at), said)
                    from = at.plusMinutes(1)
                }
            }
            val l = MyTrips.last
            if (l != null && l.tell && l.at > System.currentTimeMillis())
                all +=
                    Triple(
                        maxOf(l.at - EARLY, System.currentTimeMillis() + 1_000),
                        "bell|last",
                        notice("Last train to " + l.to + " soon", "Leave at " + l.journey.leaves + " to catch it. After that it's night buses or a cab.", "last"),
                    )
            for ((at, name, said) in all.sortedBy { it.first }.take(MOST)) kue.base.Notices.plan(name, at, said)
        }
    }

    /** The most notices an iPhone keeps for one app is 64. */
    private const val MOST = 60'''),
        without('Bells.intent', 'ring', 'BellReceiver'),
        # Asked while KueGo is in front: the notice for the stop comes with it out of sight, when it can't be.
        ('        if (Where.allowed(app)) runCatching { app.startForegroundService', '        kue.base.Notices.wish()\n        if (Where.allowed(app)) runCatching { app.startForegroundService'),
        ('LocalDateTime.parse(k.began)', 'LocalDateTime.parse(k.began!!)'),
        # The notice itself sounds and shakes: an iPhone lets an app out of sight do neither.
        instead('FollowService.wake', '''    private fun wake() =
        Bells.say(this, 33, MyTrips.spot?.words ?: "Get off next", "Your stop is coming up", "follow")'''),
    ] + drop('android.app.AlarmManager', 'android.media.AudioAttributes', 'android.media.RingtoneManager', 'android.os.VibrationEffect',
             'android.os.Vibrator', 'android.content.BroadcastReceiver'),
    'TripPages.kt': [
        ('"Your phone shakes and sounds before each stop, even when it\'s locked or on silent. In a tunnel it goes by the timetable."',
         '"Your iPhone tells you before each stop, even when it\'s locked. On silent it only shakes. In a tunnel it goes by the timetable."'),
        ('"Kept. KueGo looks at the trains before you\'d set off."', '"Kept. KueGo reminds you before you\'d set off."'),
        ('"Before you\'d set off, KueGo looks at how the trains are and says when to leave. If it\'s worse than usual, it says so in time to go earlier."',
         '"KueGo reminds you three quarters of an hour before you\'d set off. Tap the notice to see how the trains are, and when to leave."'),
    ],
    # Its box for Android's home screen: not made for the iPhone's yet.
    'KeptStops.kt': [
        without('StopWidget'),
        ('        StopWidget.look(app)\n', ''),
        ('/** The stops kept with a star: first in Near me wherever you are, and on the phone\'s home screen. */', '/** The stops kept with a star: first in Near me wherever you are. */'),
    ] + drop('android.appwidget.AppWidgetManager', 'android.appwidget.AppWidgetProvider', 'android.widget.RemoteViews'),
    'Pages.kt': [
        ('"Told when to leave, and if it\'s worse than usual"', '"A reminder before you set off, and when to leave"'),
        ('" is kept: first here, and in KueGo\'s widget for the home screen"', '" is kept: first here, wherever you are"'),
    ],
    'MapStyle.kt': [
        ('namesLast(root.getAsJsonArray("layers"))', 'namesLast(root.getAsJsonArray("layers")!!)'),
    ],
    'Lines.kt': [
        (re.compile(r'\n/\*\*\n(?: \*[^\n]*\n)* \*/\nobject Offline \{.*\Z', re.S), '\n'),
        (re.compile(r'import org\.maplibre\.[^\n]*\n'), ''),
    ],
    'Rides.kt': [
        ('Uri.parse("market://details?id=" + firm.pkg)',
         'Uri.parse("itms-apps://search.itunes.apple.com/WebObjects/MZSearch.woa/wa/search?media=software&term=" + Uri.encode(firm.name))'),
        ('i.data?.scheme == "market"', 'i.data?.scheme == "itms-apps"'),
        (""" isn't on this phone. Its page in the Play Store is open.\"""", """ is in the App Store: its page there is open.\""""),
    ],
}
