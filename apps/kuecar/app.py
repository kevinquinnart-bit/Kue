# v2026.12.31
name = 'KueCar'
saved = ['Service', 'Fill', 'Car', 'MotTest', 'Defect', 'Pump', 'Kept', 'Parked', 'Trip', 'Cost', 'Papers', 'Crash']
parts = ['place', 'senses']
plist = {
    'NSLocationWhenInUseUsageDescription': 'To find petrol stations near you, and the way back to where you parked.',
    # Of the senses only the compass is used here, and no camera.
    'NSCameraUsageDescription': None,
}
edits = {
    'Fuel.kt': [
        ('e.asJsonObject.getAsJsonArray("data")\n', 'e.asJsonObject.getAsJsonArray("data")!!\n'),
    ],
    'KitPages.kt': [
        # An iPhone tells no app when it leaves a car's Bluetooth.
        without('Radio'),
        ('                Radio()\n                return@Sheet\n', '                return@Sheet\n'),
        ('                onBack()\n            }\n            Radio()\n', '                onBack()\n            }\n'),
    ] + drop('android.bluetooth.BluetoothManager', 'android.content.pm.PackageManager', 'android.os.Build'),
}
background = ['Host.leaving += { art.kquinn.kuecar.Reminders.schedule(kue.base.Phone.app) }']
