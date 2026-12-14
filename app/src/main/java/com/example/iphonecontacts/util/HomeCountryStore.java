package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Persists the user's "default home country" (like Google Phone). The home country is used to
 * interpret numbers saved without a country code when the device is roaming abroad, and to
 * format national numbers for display.
 */
public final class HomeCountryStore {

    private static final String KEY_HOME_COUNTRY = "home_country_iso";

    /** ISO-3166 alpha-2 -> international calling code. */
    private static final String CODES = "AF:93,AL:355,DZ:213,AS:1,AD:376,AO:244,AI:1,AG:1,AR:54,AM:374,AW:297,"
            + "AU:61,AT:43,AZ:994,BS:1,BH:973,BD:880,BB:1,BY:375,BE:32,BZ:501,BJ:229,BM:1,BT:975,BO:591,"
            + "BA:387,BW:267,BR:55,IO:246,VG:1,BN:673,BG:359,BF:226,BI:257,KH:855,CM:237,CA:1,CV:238,"
            + "KY:1,CF:236,TD:235,CL:56,CN:86,CO:57,KM:269,CK:682,CR:506,HR:385,CU:53,CW:599,CY:357,"
            + "CZ:420,CD:243,DK:45,DJ:253,DM:1,DO:1,TL:670,EC:593,EG:20,SV:503,GQ:240,ER:291,EE:372,"
            + "ET:251,FK:500,FO:298,FJ:679,FI:358,FR:33,GF:594,PF:689,GA:241,GM:220,GE:995,DE:49,GH:233,"
            + "GI:350,GR:30,GL:299,GD:1,GP:590,GU:1,GT:502,GN:224,GW:245,GY:592,HT:509,HN:504,HK:852,"
            + "HU:36,IS:354,IN:91,ID:62,IR:98,IQ:964,IE:353,IL:972,IT:39,CI:225,JM:1,JP:81,JO:962,KZ:7,"
            + "KE:254,KI:686,XK:383,KW:965,KG:996,LA:856,LV:371,LB:961,LS:266,LR:231,LY:218,LI:423,"
            + "LT:370,LU:352,MO:853,MK:389,MG:261,MW:265,MY:60,MV:960,ML:223,MT:356,MH:692,MQ:596,"
            + "MR:222,MU:230,YT:262,MX:52,FM:691,MD:373,MC:377,MN:976,ME:382,MS:1,MA:212,MZ:258,MM:95,"
            + "NA:264,NR:674,NP:977,NL:31,NC:687,NZ:64,NI:505,NE:227,NG:234,NU:683,KP:850,MP:1,NO:47,"
            + "OM:968,PK:92,PW:680,PS:970,PA:507,PG:675,PY:595,PE:51,PH:63,PL:48,PT:351,PR:1,QA:974,"
            + "CG:242,RE:262,RO:40,RU:7,RW:250,WS:685,SM:378,ST:239,SA:966,SN:221,RS:381,SC:248,SL:232,"
            + "SG:65,SX:1,SK:421,SI:386,SB:677,SO:252,ZA:27,KR:82,SS:211,ES:34,LK:94,SH:290,KN:1,LC:1,"
            + "PM:508,VC:1,SD:249,SR:597,SZ:268,SE:46,CH:41,SY:963,TW:886,TJ:992,TZ:255,TH:66,TG:228,"
            + "TK:690,TO:676,TT:1,TN:216,TR:90,TM:993,TC:1,TV:688,VI:1,UG:256,UA:380,AE:971,GB:44,"
            + "US:1,UY:598,UZ:998,VU:678,VA:39,VE:58,VN:84,WF:681,YE:967,ZM:260,ZW:263";

    private static Map<String, String> codeMap;

    public static final class Country {
        @NonNull
        public final String iso;
        @NonNull
        public final String name;
        @NonNull
        public final String dialCode;

        Country(@NonNull String iso, @NonNull String name, @NonNull String dialCode) {
            this.iso = iso;
            this.name = name;
            this.dialCode = dialCode;
        }

        @NonNull
        public String label() {
            return name + " (+" + dialCode + ")";
        }
    }

    private HomeCountryStore() {
    }

    private static synchronized Map<String, String> codes() {
        if (codeMap == null) {
            Map<String, String> map = new HashMap<>();
            for (String pair : CODES.split(",")) {
                String[] parts = pair.split(":");
                map.put(parts[0], parts[1]);
            }
            codeMap = map;
        }
        return codeMap;
    }

    /** All selectable countries, sorted by name. */
    @NonNull
    public static List<Country> getCountries() {
        Map<String, String> map = codes();
        List<Country> list = new ArrayList<>(map.size());
        for (Map.Entry<String, String> e : map.entrySet()) {
            String name = new Locale("", e.getKey()).getDisplayCountry(Locale.getDefault());
            if (TextUtils.isEmpty(name)) {
                continue;
            }
            list.add(new Country(e.getKey(), name, e.getValue()));
        }
        Collections.sort(list, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return list;
    }

    @Nullable
    public static Country find(@Nullable String iso) {
        if (TextUtils.isEmpty(iso)) {
            return null;
        }
        String upper = iso.toUpperCase(Locale.ROOT);
        String code = codes().get(upper);
        if (code == null) {
            return null;
        }
        String name = new Locale("", upper).getDisplayCountry(Locale.getDefault());
        return new Country(upper, TextUtils.isEmpty(name) ? upper : name, code);
    }

    /** The saved home country, or a sensible default (SIM country, then locale, then India). */
    @NonNull
    public static Country get(@NonNull Context context) {
        String saved = prefs(context).getString(KEY_HOME_COUNTRY, null);
        Country country = find(saved);
        if (country != null) {
            return country;
        }
        country = find(simCountryIso(context));
        if (country == null) {
            country = find(Locale.getDefault().getCountry());
        }
        if (country == null) {
            country = find("IN");
        }
        return country;
    }

    public static void set(@NonNull Context context, @NonNull String iso) {
        prefs(context).edit().putString(KEY_HOME_COUNTRY, iso.toUpperCase(Locale.ROOT)).apply();
    }

    /** Country of the network the device is currently attached to (empty if unknown). */
    @Nullable
    public static String networkCountryIso(@NonNull Context context) {
        TelephonyManager tm = context.getSystemService(TelephonyManager.class);
        if (tm == null) {
            return null;
        }
        String iso = tm.getNetworkCountryIso();
        return TextUtils.isEmpty(iso) ? null : iso.toUpperCase(Locale.ROOT);
    }

    @Nullable
    private static String simCountryIso(@NonNull Context context) {
        TelephonyManager tm = context.getSystemService(TelephonyManager.class);
        if (tm == null) {
            return null;
        }
        String iso = tm.getSimCountryIso();
        return TextUtils.isEmpty(iso) ? null : iso;
    }

    /** True when the device is on a network outside the home country. */
    public static boolean isRoaming(@NonNull Context context) {
        String network = networkCountryIso(context);
        return network != null && !network.equalsIgnoreCase(get(context).iso);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
    }
}
