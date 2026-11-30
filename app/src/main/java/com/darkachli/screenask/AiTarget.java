package com.darkachli.screenask;

/** The AI apps ScreenAsk can send to. */
public enum AiTarget {
    CLAUDE("claude", "Claude", "com.anthropic.claude", new String[]{"claude.ai"}),
    GEMINI("gemini", "Gemini", "com.google.android.apps.bard", new String[]{"gemini.google.com", "g.co/gemini"}),
    CHATGPT("chatgpt", "ChatGPT", "com.openai.chatgpt", new String[]{"chatgpt.com", "chat.openai.com"});

    public final String key;
    public final String label;
    public final String pkg;
    private final String[] hosts;

    AiTarget(String key, String label, String pkg, String[] hosts) {
        this.key = key;
        this.label = label;
        this.pkg = pkg;
        this.hosts = hosts;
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
