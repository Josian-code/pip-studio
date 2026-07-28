import type { Config } from "tailwindcss";
import animate from "tailwindcss-animate";

const config: Config = {
  darkMode: ["class"],
  content: ["./index.html", "./src/**/*.{vue,js,ts,jsx,tsx}"],
  theme: {
    extend: {
      fontFamily: {
        sans: [
          "Geist",
          "-apple-system",
          "BlinkMacSystemFont",
          "SF Pro Display",
          "PingFang SC",
          "Hiragino Sans GB",
          "Microsoft YaHei",
          "Helvetica Neue",
          "sans-serif",
        ],
        mono: ["SF Mono", "JetBrains Mono", "Fira Code", "Menlo", "monospace"],
      },
      colors: {
        background: "hsl(var(--background))",
        foreground: "hsl(var(--foreground))",
        card: {
          DEFAULT: "hsl(var(--card))",
          foreground: "hsl(var(--card-foreground))",
        },
        popover: {
          DEFAULT: "hsl(var(--popover))",
          foreground: "hsl(var(--popover-foreground))",
        },
        primary: {
          DEFAULT: "hsl(var(--primary))",
          foreground: "hsl(var(--primary-foreground))",
        },
        secondary: {
          DEFAULT: "hsl(var(--secondary))",
          foreground: "hsl(var(--secondary-foreground))",
        },
        muted: {
          DEFAULT: "hsl(var(--muted))",
          foreground: "hsl(var(--muted-foreground))",
        },
        accent: {
          DEFAULT: "hsl(var(--accent))",
          foreground: "hsl(var(--accent-foreground))",
        },
        destructive: {
          DEFAULT: "hsl(var(--destructive))",
          foreground: "hsl(var(--destructive-foreground))",
        },
        border: "hsl(var(--border))",
        input: "hsl(var(--input))",
        ring: "hsl(var(--ring))",
        studio: {
          bg: "var(--studio-ui-bg)",
          elevated: "var(--studio-ui-bg-elevated)",
          surface: "var(--studio-ui-surface)",
          muted: "var(--studio-ui-surface-muted)",
          text: "var(--studio-ui-text)",
          secondary: "var(--studio-ui-text-secondary)",
          faint: "var(--studio-ui-text-faint)",
          line: "var(--studio-ui-line)",
          lineStrong: "var(--studio-ui-line-strong)",
          primary: "var(--studio-ui-primary)",
          blue: "var(--studio-ui-blue)",
          success: "var(--studio-ui-success)",
          wechat: "var(--studio-ui-wechat)",
          red: "var(--studio-ui-red)",
          amber: "var(--studio-ui-amber)",
          ai: "var(--studio-ui-ai)",
        },
      },
      borderRadius: {
        lg: "var(--radius)",
        md: "calc(var(--radius) - 2px)",
        sm: "calc(var(--radius) - 4px)",
        studioXs: "var(--studio-ui-radius-xs)",
        studioSm: "var(--studio-ui-radius-sm)",
        studioMd: "var(--studio-ui-radius-md)",
        studioLg: "var(--studio-ui-radius-lg)",
        studioXl: "var(--studio-ui-radius-xl)",
        studio2xl: "var(--studio-ui-radius-2xl)",
        studioPill: "var(--studio-ui-radius-pill)",
      },
      boxShadow: {
        studio: "0 18px 48px var(--studio-ui-shadow)",
        studioSoft: "0 10px 24px rgba(29, 29, 31, 0.045)",
      },
    },
  },
  plugins: [animate],
};

export default config;
