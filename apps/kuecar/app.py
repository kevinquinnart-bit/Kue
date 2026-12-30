# v2026.12.30
name = 'KueCar'
saved = ['Service', 'Fill', 'Car', 'MotTest', 'Defect', 'Pump']
parts = ['place']
plist = {'NSLocationWhenInUseUsageDescription': 'To find petrol stations near you.'}
edits = {
    'Fuel.kt': [
        ('e.asJsonObject.getAsJsonArray("data")\n', 'e.asJsonObject.getAsJsonArray("data")!!\n'),
    ],
}
background = ['Host.leaving += { art.kquinn.kuecar.Reminders.schedule(kue.base.Phone.app) }']
