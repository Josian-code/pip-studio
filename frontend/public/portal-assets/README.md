# Portal Assets

This directory stores generated image assets for the public Pip Studio portal.

PNG files are the design sources. The public home page references same-size WebP copies from `src/features/portal/config/portal-content.ts`.
Do not put API keys or prompt text in frontend runtime code.

After replacing a source PNG, regenerate the referenced home-page images with the installed `cwebp` encoder:

```bash
node scripts/optimize-portal-assets.mjs
```

The script keeps the PNGs, uses quality 88 with sharp YUV conversion, and checks every output's dimensions before replacing it.

The current Vue portal keeps stable filenames, but stores PNG assets by section:

```text
frontend/public/portal-assets/
  hero/
    cards/        hero-card-*.png
    details/      detail-*-stage.png
  abilities/      capability-*-v*.png
  audience/       audience-*.png
  security/       security-*.png
  auth/           auth-login-entry.png, auth-register-entry.png
  cta/            cta-*.png
  tools/
    writing/      tool-writing-*.png
    visual/       tool-visual-*.png
    video/        tool-video-*.png
    audio/        tool-audio-*.png
    music/        tool-music-*.png
    publish/      tool-publish-*.png
    review/       tool-review-*.png
```

Keep filenames unchanged when replacing an image; only replace the PNG inside its section folder.

Smoke test one image first:

```bash
PORTAL_IMAGE_API_KEY=<key> PORTAL_IMAGE_ASSET_LIMIT=1 PORTAL_IMAGE_CONCURRENCY=1 npm run generate:portal-assets
```

Full generation command:

```bash
PORTAL_IMAGE_API_KEY=<key> npm run generate:portal-assets
```

Generate the current first batch only:

```bash
PORTAL_IMAGE_API_KEY=<key> PORTAL_IMAGE_ASSET_FILTER=hero-card npm run generate:portal-assets
```

Useful local controls:

```bash
PORTAL_IMAGE_DRY_RUN=1 npm run generate:portal-assets
PORTAL_HERO_IMAGE_SIZE=1800x1200 PORTAL_IMAGE_ASSET_FILTER=hero-card npm run generate:portal-assets
PORTAL_HERO_IMAGE_SIZE=1536x1024 PORTAL_IMAGE_ASSET_FILTER=hero-card npm run generate:portal-assets
PORTAL_IMAGE_ASSET_FILTER=hero-card npm run generate:portal-assets
PORTAL_IMAGE_ASSET_LIMIT=7 npm run generate:portal-assets
PORTAL_IMAGE_FORCE=1 npm run generate:portal-assets
```

Generated images should keep the same names as the script output. The script routes each generated PNG into the section folder above.

Prompt direction, composition rules, and acceptance criteria are maintained in `docs/product-planning/04-门户设计方案.md`.

After generating images, run `npm run build:backend` from `frontend/` so the assets are copied into `src/main/resources/static/assets/images/portal-assets/` for the Spring Boot static container.
