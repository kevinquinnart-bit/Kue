// v2026.12.24
package art.kquinn.kuehealth

// Made-up files in each place's own layout, read the way a person's would be.

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BringTest {
    private val zone = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2026, 12, 23)

    private fun read(vararg files: Pair<String, String>): Pair<Map<String, PastFrom>, List<String>> {
        val g = Gather(zone, today)
        for ((n, t) in files) Bring.take(n, ByteArrayInputStream(t.toByteArray()), g)
        return g.done().associateBy { it.name } to
            g.left.map { it.name + ": " + it.why + if (it.detail.isEmpty()) "" else " [" + it.detail + "]" }
    }

    @Test
    fun samsungNamesOldAndNew() {
        assertEquals("trend", Bring.samsung("Daily Step Count Trend/Daily Step Count Trend.csv"))
        assertEquals("pedometer", Bring.samsung("Pedometer Day Summary/Pedometer Day Summary.csv"))
        assertEquals("oxygen", Bring.samsung("Oxygen Saturation (SpO2)/Oxygen Saturation (SpO2).csv"))
        assertEquals("heart", Bring.samsung("com.samsung.shealth.tracker.heart_rate.20211103101010.csv"))
        assertEquals("stage", Bring.samsung("a/com.samsung.health.sleep_stage.20211103101010.csv"))
        assertEquals("weight", Bring.samsung("Weight/Weight.csv"))
        assertNull(Bring.samsung("Exercise Weather/Exercise Weather.csv"))
        assertNull(Bring.samsung("weight.csv"))
        assertNull(Bring.samsung("com.samsung.shealth.sleep_goal.20211103101010.csv"))
        assertFalse(Bring.likely("Samsung Pass/Samsung Pass.csv"))
        assertFalse(Bring.likely("Contact/Contact.csv"))
        assertFalse(Bring.likely("Samsung_Health_User.csv"))
        assertFalse(Bring.likely("File_Description_Samsung_Health.pdf"))
    }

    @Test
    fun samsungStepsAreNeverCountedTwice() {
        val (r, odd) =
            read(
                "Daily Step Count Trend/Daily Step Count Trend.csv" to
                    "day_time,count,distance,source_type,binning_data\n1552348800000,6000,4300.5,0,\"[{\"\"count\"\":1}]\"\n1552348800000,7000,5000,1,x\n1552348800000,8204,5900,-2,x\n1552435200000,100,70,0,x\n",
                // The same days again from the pedometer, and one only it has.
                "Pedometer Day Summary/Pedometer Day Summary.csv" to
                    "step_count,day_time,distance\n9999,2019-03-12 00:00:00.000,1\n4000,2019-03-14 00:00:00.000,2900\n",
            )
        val d = r.getValue(Bring.SAMSUNG).days
        assertEquals(listOf("2019-03-12", "2019-03-13", "2019-03-14"), d.keys.toList())
        assertEquals(8204L, d.getValue("2019-03-12").steps)
        assertEquals(5900.0, d.getValue("2019-03-12").metres, 0.0)
        assertEquals(4000L, d.getValue("2019-03-14").steps)
        assertEquals(emptyList<String>(), odd)
    }

    @Test
    fun samsungPhoneDownload() {
        val (r, odd) =
            read(
                // First line is about the file; names carry Samsung's own prefix; each row ends with an extra comma.
                "com.samsung.shealth.tracker.heart_rate.20211103101010.csv" to
                    "com.samsung.shealth.tracker.heart_rate,6313003,4\ncreate_time,com.samsung.health.heart_rate.start_time,com.samsung.health.heart_rate.time_offset,com.samsung.health.heart_rate.min,com.samsung.health.heart_rate.max,com.samsung.health.heart_rate.heart_rate\n2021-07-02 09:00:00.000,2021-07-01 23:30:00.000,UTC+0100,50.0,70.0,60.0,\n2021-07-02 09:00:00.000,2021-07-02 09:00:00.000,UTC+0100,0.0,0.0,80.0,\n",
                "com.samsung.shealth.sleep.20211103101010.csv" to
                    "com.samsung.shealth.sleep,1,2\ncom.samsung.health.sleep.start_time,com.samsung.health.sleep.end_time,com.samsung.health.sleep.time_offset,com.samsung.health.sleep.datauuid\n2021-07-01 22:00:00.000,2021-07-02 06:00:00.000,UTC+0100,abc\n2021-07-01 22:05:00.000,2021-07-02 05:55:00.000,UTC+0100,def\n",
                "com.samsung.health.sleep_stage.20211103101010.csv" to
                    "com.samsung.health.sleep_stage,1,2\nstart_time,sleep_id,end_time,stage,time_offset\n2021-07-01 22:00:00.000,abc,2021-07-02 00:00:00.000,40003,UTC+0100\n2021-07-02 00:00:00.000,abc,2021-07-02 05:30:00.000,40002,UTC+0100\n2021-07-02 05:30:00.000,abc,2021-07-02 06:00:00.000,40001,UTC+0100\n",
                "com.samsung.health.weight.20211103101010.csv" to
                    "com.samsung.health.weight,1,2\nstart_time,weight,body_fat,time_offset\n2021-07-02 07:00:00.000,84.2,25.1,UTC+0100\n",
                "com.samsung.shealth.blood_pressure.20211103101010.csv" to
                    "x,1,2\ncom.samsung.health.blood_pressure.start_time,com.samsung.health.blood_pressure.systolic,com.samsung.health.blood_pressure.diastolic,com.samsung.health.blood_pressure.time_offset\n2021-07-02 07:00:00.000,128.0,82.0,UTC+0100\n2021-07-02 07:05:00.000,12.0,82.0,UTC+0100\n",
                "com.samsung.shealth.exercise.20211103101010.csv" to
                    "x,1,2\ncom.samsung.health.exercise.start_time,com.samsung.health.exercise.end_time,com.samsung.health.exercise.duration,com.samsung.health.exercise.time_offset\n2021-07-02 07:00:00.000,2021-07-02 07:40:00.000,1800000,UTC+0100\n2021-07-02 07:00:00.000,2021-07-02 07:40:00.000,1800000,UTC+0100\n",
            )
        assertEquals(emptyList<String>(), odd)
        val p = r.getValue(Bring.SAMSUNG)
        // Half past midnight in summer is the 2nd where the person was.
        assertEquals(PastDay(0, 0.0, 50, 70, 80), p.days.getValue("2021-07-02"))
        val n = p.nights.getValue("2021-07-02")
        assertEquals(listOf(450L, 120L, 330L, 30L), listOf(n.asleep, n.deep, n.light, n.awake))
        assertEquals(84.2, p.spots.getValue("WEIGHT").single().a, 0.0)
        assertEquals(128.0, p.spots.getValue("PRESSURE").single().a, 0.0)
        assertEquals(30.0, p.spots.getValue("EXERCISE").single().a, 0.0)
    }

    @Test
    fun aFileItCantMakeOutIsNamedWithoutItsReadings() {
        val (r, odd) = read("Weight/Weight.csv" to "alpha,beta,gamma\n2021-07-02,84.2,x\n")
        assertTrue(r.isEmpty())
        assertEquals("Weight.csv: Its columns are new to KueHealth [alpha,beta,gamma]", odd.single())
        val (_, bare) = read("Weight/Weight.csv" to "2021,84.2,secret 9\n2022,85,z\n")
        assertTrue(bare.single(), bare.single().none { it in '0'..'8' })
        val (_, date) = read("Weight/Weight.csv" to "start_time,weight\n21st of July,84.2\n")
        assertEquals(
            "Weight.csv: Its dates are written in a way new to KueHealth [date like 99st of July in starttime]",
            date.single(),
        )
        assertEquals(
            "Weight.csv: Empty: headings but no readings",
            read("Weight/Weight.csv" to "start_time,weight\n").second.single(),
        )
    }

    @Test
    fun everyFileIsAnsweredFor() {
        val (r, odd) =
            read(
                "whatever.txt" to "When,Weight (kg)\n2021-07-02 08:00,80\n",
                "letter.pdf" to "%PDF",
                "notes.txt" to "Dear all,\nhello there\n",
                "x.json" to "{\"a_b\":1}",
                "page.xml" to "<html></html>",
                "none.csv" to "",
                // A goal of 6,000 steps isn't 6,000 steps, nor is a record.
                "Activity Goal/Activity Goal.csv" to "set_time,steps\n2021-07-02 08:00:00,6000\n",
                "Food Intake/Food Intake.csv" to "start_time,calorie,amount\n2021-07-02 08:00:00,60,1\n",
            )
        assertEquals(80.0, r.getValue(Bring.OTHER).spots.getValue("WEIGHT").single().a, 0.0)
        assertEquals(1, r.size)
        assertTrue(r.getValue(Bring.OTHER).days.isEmpty())
        assertEquals(
            listOf("letter.pdf", "notes.txt", "x.json", "page.xml", "none.csv", "Activity Goal.csv", "Food Intake.csv"),
            odd.map { it.substringBefore(":") },
        )
        assertEquals(listOf(Left("a (2 files)", "why")), Bring.gathered(listOf(Left("a", "why"), Left("a", "why"))))
    }

    @Test
    fun datesAndTablesWrittenOtherWays() {
        // Each file: the same day's steps, written another way.
        for (t in
            listOf(
                "day_time,step_count\n1552348800000.0,8204\n",
                "day_time,step_count\n1.5523488E12,8204\n",
                "day_time;step_count\n20190312000000;8204\n",
                "Day Time,Step Count\n2019-03-12T00:00:00.000Z,8204\n",
                "step_count,day_time\n8204,\"Mar 12, 2019 12:00:00 AM\"\n",
                "step_count,day_time\n8204,Tue Mar 12 00:00:00 UTC 2019\n",
                "step_count\tday_time\n8204\t12 March 2019\n",
                // Detail packed in before the columns that matter: quoted with backslashes, and not quoted at all.
                "binning_data,day_time,step_count\n\"[{\\\"count\\\":1,\\\"speed\\\":2}]\",1552348800000,8204\n",
                "binning_data,day_time,step_count\n[{\"count\":1,\"speed\":2},{\"count\":3}],1552348800000,8204\n",
                // No heading that says when: the column that holds dates, never the one saying when the row was made.
                "create_stamp,walked_on,step_count\n2020-01-01 00:00:00,2019-03-12 00:00:00,8204\n",
            )) {
            val (r, odd) = read("Pedometer Day Summary/Pedometer Day Summary.csv" to t)
            assertEquals(t + odd, setOf("2019-03-12"), r[Bring.SAMSUNG]?.days?.keys)
            assertEquals(8204L, r.getValue(Bring.SAMSUNG).days.getValue("2019-03-12").steps)
        }
    }

    @Test
    fun listsWithoutTellingNames() {
        val (r, _) =
            read(
                "a.json" to "[{\"calendarDate\":\"2021-01-02\",\"totalSteps\":9100}]",
                "b.json" to "[{\"logId\":1,\"weight\":80.0,\"bmi\":25.2,\"date\":\"06/02/20\",\"time\":\"07:00:00\"}]",
            )
        assertEquals(setOf(Bring.GARMIN, Bring.FITBIT), r.keys)
    }

    private fun locked(dir: File, name: String, how: EncryptionMethod, vararg files: Pair<String, String>): File {
        val f = File(dir, name)
        ZipFile(f, "right one".toCharArray()).use { z ->
            for ((n, t) in files) z.addStream(
                ByteArrayInputStream(t.toByteArray()),
                ZipParameters().apply {
                    fileNameInZip = n
                    isEncryptFiles = true
                    encryptionMethod = how
                },
            )
        }
        return f
    }

    @Test
    fun lockedZips() {
        val dir = Files.createTempDirectory("bring").toFile()
        for (how in listOf(EncryptionMethod.AES, EncryptionMethod.ZIP_STANDARD)) {
            val z =
                locked(
                    dir,
                    "$how.zip",
                    how,
                    "Weight/Weight.csv" to "start_time,weight\n2021-07-02 07:00:00.000,84.2\n",
                    "Contact/Contact.csv" to "name\nA\n",
                )
            fun go(vararg p: String, g: Gather = Gather(zone, today)) = runCatching {
                Bring.zip(z, z.name, p.toList(), g)
                g
            }
            assertFalse((go().exceptionOrNull() as Locked).wrong)
            assertTrue((go("wrong").exceptionOrNull() as Locked).wrong)
            val g = go("wrong", "right one").getOrThrow()
            assertEquals(listOf("Weight.csv"), g.used)
            assertEquals(listOf("Contact.csv"), g.left.map { it.name })
            // The same zip again adds nothing.
            go("right one", g = g)
            assertEquals(1, g.used.size)
            assertEquals(2, g.left.count { it.why == "Already read" })
            assertEquals(84.2, g.done().single().spots.getValue("WEIGHT").single().a, 0.0)
            assertEquals(1, Bring.tables(z))
        }
        // Nothing to do with health inside: no password is asked for, unless it is the only file picked.
        val pass = locked(dir, "pass.zip", EncryptionMethod.AES, "Samsung Pass/Samsung Pass.csv" to "x\n1\n")
        Gather(zone, today).let { g ->
            Bring.zip(pass, "pass.zip", emptyList(), g)
            assertEquals("pass.zip", g.left.single().name)
        }
        assertTrue(
            runCatching { Bring.zip(pass, "pass.zip", emptyList(), Gather(zone, today), ask = true) }.exceptionOrNull()
                is Locked
        )
        // A zip inside a zip, whatever it is called.
        val outer = File(dir, "outer.zip")
        val inner =
            File(dir, "inner.zip").also { f ->
                ZipFile(f).use {
                    it.addStream(
                        ByteArrayInputStream("Date,Steps\n2021-07-02,5000\n".toByteArray()),
                        ZipParameters().apply { fileNameInZip = "s.csv" },
                    )
                }
            }
        ZipFile(outer).use {
            it.addFile(inner)
            it.addStream(
                ByteArrayInputStream(ByteArray(3)),
                ZipParameters().apply { fileNameInZip = "a/jsons/x/1.json" },
            )
        }
        Gather(zone, today).let { g ->
            Bring.zip(outer, "outer.zip", emptyList(), g)
            assertEquals(listOf("s.csv"), g.used)
            assertEquals(listOf(Bring.FINE), g.left)
        }
        dir.deleteRecursively()
    }

    @Test
    fun samsungsOwnKindOfZip() {
        val dir = Files.createTempDirectory("bring").toFile()
        val tree = File(dir, "Weight").apply { mkdirs() }
        File(tree, "Weight.csv").writeText("start_time,weight\n2021-07-02 07:00:00.000,84.2\n")
        val z = File(dir, "s.zip")
        // Made ready to split, but small enough for one part: that puts a mark before the first file.
        ZipFile(z, "right one".toCharArray())
            .createSplitZipFileFromFolder(
                tree,
                ZipParameters().apply {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                },
                true,
                10_000_000L,
            )
        assertEquals(listOf<Byte>(80, 75, 7, 8, 80, 75, 3, 4), z.readBytes().take(8))
        assertTrue(Bring.zipped(z.readBytes().copyOf(4)))
        assertEquals(1, Bring.tables(z))
        val g = Gather(zone, today)
        Bring.zip(z, "s.zip", listOf("right one"), g)
        assertEquals(84.2, g.done().single().spots.getValue("WEIGHT").single().a, 0.0)
        dir.deleteRecursively()
    }

    @Test
    fun apple() {
        fun rec(t: String, src: String, unit: String, a: String, b: String, v: String) =
            "<Record type=\"$t\" sourceName=\"$src\" device=\"&lt;&lt;HKDevice: 0x1>, name:x\" unit=\"$unit\" startDate=\"$a\" endDate=\"$b\" value=\"$v\"/>\n"
        val s = "HKCategoryTypeIdentifierSleepAnalysis"
        val v = "HKCategoryValueSleepAnalysis"
        val x =
            "<?xml version=\"1.0\"?>\n<!DOCTYPE HealthData [\n<!ELEMENT HealthData (ExportDate|Me)*>\n<!ATTLIST Record type CDATA #REQUIRED>\n]>\n<HealthData locale=\"en_GB\">\n" +
                // The phone and the watch both counted: the fuller one, not both.
                rec(
                    "HKQuantityTypeIdentifierStepCount",
                    "iPhone",
                    "count",
                    "2020-01-05 08:00:00 +0000",
                    "2020-01-05 08:10:00 +0000",
                    "900",
                ) +
                rec(
                    "HKQuantityTypeIdentifierStepCount",
                    "Watch",
                    "count",
                    "2020-01-05 08:00:00 +0000",
                    "2020-01-05 08:10:00 +0000",
                    "700",
                ) +
                rec(
                    "HKQuantityTypeIdentifierStepCount",
                    "Watch",
                    "count",
                    "2020-01-05 09:00:00 +0000",
                    "2020-01-05 09:10:00 +0000",
                    "800",
                ) +
                rec(
                    "HKQuantityTypeIdentifierBodyMass",
                    "Scales",
                    "lb",
                    "2020-01-05 09:00:00 +0000",
                    "2020-01-05 09:00:00 +0000",
                    "176.37",
                ) +
                rec(
                    "HKQuantityTypeIdentifierOxygenSaturation",
                    "Watch",
                    "%",
                    "2020-01-05 09:00:00 +0000",
                    "2020-01-05 09:00:00 +0000",
                    "0.97",
                ) +
                rec(
                    "HKQuantityTypeIdentifierBloodPressureSystolic",
                    "Cuff",
                    "mmHg",
                    "2020-01-05 09:00:00 +0000",
                    "2020-01-05 09:00:00 +0000",
                    "131",
                ) +
                rec(
                    "HKQuantityTypeIdentifierBloodPressureDiastolic",
                    "Cuff",
                    "mmHg",
                    "2020-01-05 09:00:00 +0000",
                    "2020-01-05 09:00:00 +0000",
                    "84",
                ) +
                rec(s, "Watch", "", "2020-01-04 23:00:00 +0000", "2020-01-05 07:00:00 +0000", v + "InBed") +
                rec(s, "Watch", "", "2020-01-04 23:30:00 +0000", "2020-01-05 03:30:00 +0000", v + "AsleepCore") +
                rec(s, "Watch", "", "2020-01-05 03:30:00 +0000", "2020-01-05 04:00:00 +0000", v + "Awake") +
                rec(s, "Watch", "", "2020-01-05 04:00:00 +0000", "2020-01-05 06:00:00 +0000", v + "AsleepDeep") +
                rec(s, "iPhone", "", "2020-01-05 23:00:00 +0000", "2020-01-06 07:00:00 +0000", v + "InBed") +
                "<Workout workoutActivityType=\"x\" duration=\"32.5\" durationUnit=\"min\" sourceName=\"Watch\" startDate=\"2020-01-05 09:00:00 +0000\" endDate=\"2020-01-05 09:32:30 +0000\">\n</Workout></HealthData>"
        val (r, odd) = read("apple_health_export/export.xml" to x)
        assertEquals(emptyList<String>(), odd)
        val p = r.getValue(Bring.APPLE)
        assertEquals(1500L, p.days.getValue("2020-01-05").steps)
        assertEquals(80.0, p.spots.getValue("WEIGHT").single().a, 0.01)
        assertEquals(97.0, p.spots.getValue("OXYGEN").single().a, 0.0)
        assertEquals(84.0, p.spots.getValue("PRESSURE").single().b, 0.0)
        assertEquals(32.5, p.spots.getValue("EXERCISE").single().a, 0.0)
        p.nights.getValue("2020-01-05").let {
            assertEquals(listOf(360L, 120L, 240L, 30L), listOf(it.asleep, it.deep, it.light, it.awake))
        }
        assertEquals(480L, p.nights.getValue("2020-01-06").asleep)
    }

    @Test
    fun fitbit() {
        val (r, odd) =
            read(
                // Counted in UTC: half past eleven at night in summer is the next day.
                "Takeout/Fitbit/Global Export Data/steps-2020-06-01.json" to
                    "[{\"dateTime\":\"06/01/20 08:00:00\",\"value\":\"100\"},{\"dateTime\":\"06/01/20 08:00:00\",\"value\":\"100\"},{\"dateTime\":\"06/01/20 23:30:00\",\"value\":\"7\"}]",
                "Takeout/Fitbit/Global Export Data/weight-2020-06-01.json" to
                    "[{\"logId\":1,\"weight\":176.4,\"bmi\":25.2,\"date\":\"06/01/20\",\"time\":\"07:00:00\"},{\"logId\":2,\"weight\":80.0,\"bmi\":25.2,\"date\":\"06/02/20\",\"time\":\"07:00:00\"}]",
                "Takeout/Fitbit/Global Export Data/sleep-2020-06-01.json" to
                    "[{\"logId\":1,\"dateOfSleep\":\"2020-06-02\",\"startTime\":\"2020-06-01T23:00:00.000\",\"endTime\":\"2020-06-02T01:00:00.000\",\"levels\":{\"data\":[{\"dateTime\":\"2020-06-01T23:00:00.000\",\"level\":\"wake\",\"seconds\":600},{\"dateTime\":\"2020-06-01T23:10:00.000\",\"level\":\"deep\",\"seconds\":6600}]}}]",
                "Takeout/Fitbit/Global Export Data/resting_heart_rate-2020-06-01.json" to
                    "[{\"dateTime\":\"06/01/20 00:00:00\",\"value\":{\"date\":\"06/01/20\",\"value\":61.4,\"error\":3}},{\"dateTime\":\"06/02/20 00:00:00\",\"value\":{\"date\":null,\"value\":0.0,\"error\":0}}]",
                "Takeout/Fitbit/Global Export Data/heart_rate-2020-06-01.json" to
                    "[{\"dateTime\":\"06/01/20 08:00:00\",\"value\":{\"bpm\":70,\"confidence\":2}},{\"dateTime\":\"06/01/20 08:00:05\",\"value\":{\"bpm\":90,\"confidence\":3}}]",
            )
        assertEquals(emptyList<String>(), odd)
        val p = r.getValue(Bring.FITBIT)
        assertEquals(PastDay(100, 0.0, 70, 80, 90), p.days.getValue("2020-06-01"))
        assertEquals(7L, p.days.getValue("2020-06-02").steps)
        for (w in p.spots.getValue("WEIGHT")) assertEquals(80.0, w.a, 0.05)
        assertEquals(110L, p.nights.getValue("2020-06-02").asleep)
        assertEquals(61.4, p.spots.getValue("RESTING").single().a, 0.0)
    }

    @Test
    fun garmin() {
        val (r, _) =
            read(
                "DI_CONNECT/DI-Connect-Aggregator/UDSFile_2021-01-01_2021-04-11.json" to
                    "[{\"calendarDate\":\"2021-01-02\",\"totalSteps\":9100,\"totalDistanceMeters\":7000,\"restingHeartRate\":55},{\"calendarDate\":{\"date\":\"Jan 3, 2021 12:00:00 AM\"},\"totalSteps\":50}]",
                "DI_CONNECT/DI-Connect-Wellness/2021-01-01_2021-04-11_1_sleepData.json" to
                    "[{\"sleepStartTimestampGMT\":\"2021-01-01T23:00:00.0\",\"sleepEndTimestampGMT\":\"2021-01-02T07:00:00.0\",\"calendarDate\":\"2021-01-02\",\"deepSleepSeconds\":3600,\"lightSleepSeconds\":18000,\"remSleepSeconds\":5400,\"awakeSleepSeconds\":1800}]",
            )
        val p = r.getValue(Bring.GARMIN)
        assertEquals(PastDay(9100, 7000.0), p.days.getValue("2021-01-02"))
        assertEquals(50L, p.days.getValue("2021-01-03").steps)
        p.nights.getValue("2021-01-02").let {
            assertEquals(listOf(450L, 60L, 300L, 90L, 30L), listOf(it.asleep, it.deep, it.light, it.rem, it.awake))
        }
    }

    @Test
    fun plainTables() {
        val (r, odd) =
            read(
                "bp.csv" to
                    "Date,\"Heart rate\",\"Systolic (mmHg)\",\"Diastolic (mmHg)\",Comments\n\"2021-01-02 09:00:00\",60,130,85,\n",
                "withings/weight.csv" to "Date,\"Weight (kg)\",\"Fat mass (kg)\"\n\"2021-01-02 09:00:00\",81.5,20\n",
                // Any day past the 12th settles which way round the dates are.
                "mine.csv" to "Date;Steps;Weight\n03/04/2021;5000;80\n25/04/2021;6000;80\n",
            )
        assertEquals(130.0, r.getValue(Bring.WITHINGS).spots.getValue("PRESSURE").single().a, 0.0)
        assertEquals(81.5, r.getValue(Bring.WITHINGS).spots.getValue("WEIGHT").single().a, 0.0)
        assertEquals(setOf("2021-04-03", "2021-04-25"), r.getValue(Bring.OTHER).days.keys)
        assertNull(r.getValue(Bring.OTHER).spots["WEIGHT"])
        assertTrue(odd.single().startsWith("mine.csv: Weight left out: no unit"))
    }

    @Test
    fun timesEveryWayRound() {
        fun at(t: String, o: String = "", utc: Boolean = false) = Bring.moment(t, o, zone, utc)!!
        assertEquals("2021-07-01T06:10:00Z", at("2021-07-01 07:10:00").at.toString())
        assertEquals("2021-07-01T07:10:00Z", at("2021-07-01 07:10:00.000", utc = true).at.toString())
        assertEquals("2021-07-01T05:10:00Z", at("2021-07-01T07:10:00+02:00").at.toString())
        assertEquals("2021-07-02", at("2021-07-01 20:10:00", "UTC+0530", true).day.toString())
        assertEquals("2021-07-02", at("1625188200000", "3600000", true).day.toString())
        assertEquals("2021-07-01T18:10:00Z", at("1/7/2021 7:10 PM").at.toString())
        assertNull(Bring.moment("84.2", "", zone, true))
        assertNull(Bring.moment("6313003", "", zone, true))
    }

    @Test
    fun broughtInAgain() {
        val a =
            PastFrom(
                "Samsung Health",
                mapOf("2021-01-01" to PastDay(5000, 3000.0, 50, 60, 70)),
                emptyMap(),
                mapOf("WEIGHT" to listOf(Spot(1, 80.0))),
            )
        assertEquals(a, PastSums.join(a, a))
        val b = PastFrom("Fitbit", mapOf("2021-01-01" to PastDay(5200, 3100.0), "2021-02-01" to PastDay(1)))
        val all = PastSums.all(listOf(a, b))
        assertEquals(PastDay(5200, 3100.0, 50, 60, 70), all.days.getValue("2021-01-01"))
        assertEquals("Jan 2021 to Feb 2021", PastSums.span(PastSums.all(listOf(PastFrom("x", b.days))), zone))
        assertEquals(
            listOf(5200L, 1L),
            PastSums.months(all.days.entries.associate { LocalDate.parse(it.key) to it.value.steps }, 2021).take(2),
        )
    }

    @Test
    fun manyMoments() {
        val s = Longs()
        for (i in 0L until 200_000L) assertTrue(s.add(i * 60_000))
        for (i in 0L until 200_000L step 7) assertFalse(s.add(i * 60_000))
    }
}
