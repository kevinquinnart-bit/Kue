# v2026.12.30
import re

name = 'KueGo'
parts = ['place']
swift = ['openMap']
files = ['swift/Map.swift']
packages = [{'name': 'MapLibre', 'product': 'MapLibre', 'from': '6.10.0',
             'url': 'https://github.com/maplibre/maplibre-gl-native-distribution'}]
plist = {'NSLocationWhenInUseUsageDescription': 'To plan journeys from where you are and show what is near you.'}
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
