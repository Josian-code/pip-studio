FROM rssbridge/rss-bridge@sha256:ca00e6d11fe0dc3a466c741cc8906163a2461d7deb1ae46bc2fabbdcb21c1b7b

COPY config.ini.php.template /opt/pip-studio-rss-bridge/config.ini.php.template
COPY docker-entrypoint.sh /opt/pip-studio-rss-bridge/docker-entrypoint.sh

RUN mkdir -p /config \
    && chmod +x /opt/pip-studio-rss-bridge/docker-entrypoint.sh

ENTRYPOINT ["/opt/pip-studio-rss-bridge/docker-entrypoint.sh"]
