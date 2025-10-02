package ua.university.lab1;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

public final class Utils {
	private Utils() {}

	public static String urlEncode(String s) {
		try {
			return URLEncoder.encode(s, "UTF-8");
		} catch (UnsupportedEncodingException e) {
			throw new RuntimeException(e);
		}
	}
} 