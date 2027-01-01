package com.vyperia.rpc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

record Presence(String name, String details, String state, long start, String image, int type, long end, String largeText, String smallImage, String smallText) {
    Presence(String name,String details,String state,long start,String image,int type){this(name,details,state,start,image,type,0,name,"","");}
    Presence {
        name=limit(name,128);
        details=uniqueLine(name,details);
        state=uniqueLine(name,state);
        largeText=limit(largeText,128); smallText=limit(smallText,128); smallImage=smallImage==null?"":smallImage;
    }
    static String uniqueLine(String name,String value) {
        String line=limit(value,128);
        if(name.isEmpty())return line;
        if(line.equalsIgnoreCase(name)||line.equalsIgnoreCase("Playing "+name)
            ||line.equalsIgnoreCase("Watching "+name)||line.equalsIgnoreCase("Listening to "+name)
            ||line.equalsIgnoreCase("Competing in "+name))return "";
        return line;
    }
    private static final Pattern FIELD = Pattern.compile("\\{(app|phone|model|android|api|battery)\\}");

    record Fields(String app, String phone, String model, String android, String api, String battery) {
        String value(String key) {
            return switch (key) {
                case "app" -> app;
                case "phone" -> phone;
                case "model" -> model;
                case "android" -> android;
                case "api" -> api;
                case "battery" -> battery;
                default -> "";
            };
        }
    }

    static Presence format(Fields fields, String details, String state, long start, String image, int type) {
        return new Presence(limit(fields.app, 128), render(details, fields), render(state, fields), start, image, type);
    }

    static String render(String template, Fields fields) {
        Matcher match = FIELD.matcher(template);
        StringBuffer text = new StringBuffer();
        while (match.find()) match.appendReplacement(text, Matcher.quoteReplacement(fields.value(match.group(1))));
        match.appendTail(text);
        String result = limit(text.toString(), 128);
        return result.codePointCount(0, result.length()) >= 2 ? result : "";
    }

    static String limit(String text, int max) {
        String clean = (text == null ? "" : text).replaceAll("[\\p{Cntrl}]+", " ").trim();
        return clean.codePointCount(0, clean.length()) <= max ? clean
            : clean.substring(0, clean.offsetByCodePoints(0, max)).trim();
    }
}
