// v2026.12.31
package art.kquinn.kuephone

/** The time zones of the countries an iPhone doesn't name them for: the one most of its people live in, or both where there are two. */
internal object Countries {
    private val all: Map<String, List<String>> by lazy {
        ("EG Africa/Cairo;ZA Africa/Johannesburg;GR Europe/Athens;NL Europe/Amsterdam;BE Europe/Brussels;" +
                "FR Europe/Paris;HU Europe/Budapest;IT Europe/Rome;RO Europe/Bucharest;CH Europe/Zurich;AT Europe/Vienna;" +
                "GB Europe/London;DK Europe/Copenhagen;SE Europe/Stockholm;NO Europe/Oslo;PL Europe/Warsaw;DE Europe/Berlin;" +
                "PE America/Lima;AR America/Argentina/Buenos_Aires;CO America/Bogota;VE America/Caracas;MY Asia/Kuala_Lumpur;" +
                "PH Asia/Manila;SG Asia/Singapore;TH Asia/Bangkok;JP Asia/Tokyo;KR Asia/Seoul;VN Asia/Ho_Chi_Minh;" +
                "TR Europe/Istanbul;IN Asia/Kolkata;PK Asia/Karachi;AF Asia/Kabul;LK Asia/Colombo;IR Asia/Tehran;" +
                "MA Africa/Casablanca;DZ Africa/Algiers;TN Africa/Tunis;LY Africa/Tripoli;GM Africa/Banjul;SN Africa/Dakar;" +
                "LR Africa/Monrovia;SL Africa/Freetown;GH Africa/Accra;NG Africa/Lagos;CM Africa/Douala;AO Africa/Luanda;" +
                "RW Africa/Kigali;ET Africa/Addis_Ababa;SO Africa/Mogadishu;KE Africa/Nairobi;TZ Africa/Dar_es_Salaam;" +
                "UG Africa/Kampala;MZ Africa/Maputo;ZM Africa/Lusaka;ZW Africa/Harare;NA Africa/Windhoek;MW Africa/Blantyre;" +
                "LS Africa/Maseru;BW Africa/Gaborone;SZ Africa/Mbabane;LU Europe/Luxembourg;IE Europe/Dublin;" +
                "IS Atlantic/Reykjavik;AL Europe/Tirane;MT Europe/Malta;CY Asia/Nicosia;FI Europe/Helsinki;BG Europe/Sofia;" +
                "LT Europe/Vilnius;LV Europe/Riga;EE Europe/Tallinn;MD Europe/Chisinau;AM Asia/Yerevan;BY Europe/Minsk;" +
                "UA Europe/Kyiv;RS Europe/Belgrade;ME Europe/Podgorica;XK Europe/Belgrade;HR Europe/Zagreb;" +
                "SI Europe/Ljubljana;BA Europe/Sarajevo;MK Europe/Skopje;CZ Europe/Prague;SK Europe/Bratislava;" +
                "GT America/Guatemala;SV America/El_Salvador;HN America/Tegucigalpa;NI America/Managua;CR America/Costa_Rica;" +
                "PA America/Panama;HT America/Port-au-Prince;BO America/La_Paz;GY America/Guyana;PY America/Asuncion;" +
                "SR America/Paramaribo;UY America/Montevideo;TL Asia/Dili;BN Asia/Brunei;" +
                "PG Pacific/Port_Moresby,Pacific/Bougainville;FJ Pacific/Fiji;HK Asia/Hong_Kong;MO Asia/Macau;" +
                "KH Asia/Phnom_Penh;LA Asia/Vientiane;BD Asia/Dhaka;TW Asia/Taipei;MV Indian/Maldives;LB Asia/Beirut;" +
                "JO Asia/Amman;SY Asia/Damascus;IQ Asia/Baghdad;KW Asia/Kuwait;SA Asia/Riyadh;YE Asia/Aden;OM Asia/Muscat;" +
                "PS Asia/Gaza;AE Asia/Dubai;IL Asia/Jerusalem;BH Asia/Bahrain;QA Asia/Qatar;BT Asia/Thimphu;" +
                "MN Asia/Ulaanbaatar,Asia/Hovd;NP Asia/Kathmandu;TJ Asia/Dushanbe;TM Asia/Ashgabat;AZ Asia/Baku;" +
                "GE Asia/Tbilisi;KG Asia/Bishkek;UZ Asia/Samarkand;")
            .split(';')
            .filter { it.isNotEmpty() }
            .associate { it.take(2) to it.drop(3).split(',') }
    }

    fun of(country: String): List<String> = all[country].orEmpty()
}
