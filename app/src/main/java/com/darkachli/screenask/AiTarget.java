package com.darkachli.screenask;

/** The AI apps ScreenAsk can send to. */
public enum AiTarget {
    // Brand-like colors: Claude orange, Gemini blue, ChatGPT green.
    CLAUDE("claude", "Claude", "com.anthropic.claude", new String[]{"claude.ai"}, 0xFFD97757),
    GEMINI("gemini", "Gemini", "com.google.android.apps.bard", new String[]{"gemini.google.com", "g.co/gemini"}, 0xFF4285F4),
    CHATGPT("chatgpt", "ChatGPT", "com.openai.chatgpt", new String[]{"chatgpt.com", "chat.openai.com"}, 0xFF10A37F);

    public final String key;
    public final String label;
    public final String pkg;
    /** Packages whose windows show this AI's chat (Gemini's chat runs inside the Google app). */
    public final String[] uiPkgs;
    private final String[] hosts;

    public final int color;

    AiTarget(String key, String label, String pkg, String[] hosts, int color) {
        this.color = color;
        this.key = key;
        this.label = label;
        this.pkg = pkg;
        this.uiPkgs = key.equals("gemini")
                ? new String[]{pkg, "com.google.android.googlequicksearchbox"}
                : new String[]{pkg};
        this.hosts = hosts;
    }

    public boolean ownsPackage(CharSequence p) {
        if (p == null) return false;
        for (String u : uiPkgs) if (u.contentEquals(p)) return true;
        return false;
    }

    public static AiTarget fromKey(String key) {
        for (AiTarget t : values()) if (t.key.equals(key)) return t;
        return CLAUDE;
    }

    /** Guesses the AI app from a conversation link, or returns null. */
    public static AiTarget fromLink(String link) {
        if (link == null) return null;
        String l = link.toLowerCase();
        for (AiTarget t : values())
            for (String h : t.hosts) if (l.contains(h)) return t;
        return null;
    }
}
