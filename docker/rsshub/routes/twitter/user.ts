import { execFile } from 'node:child_process';
import { promisify } from 'node:util';

import { load } from 'cheerio';

import type { Route } from '@/types';
import { ViewType } from '@/types';
import logger from '@/utils/logger';

import api from './api';
import utils from './utils';

const execFileAsync = promisify(execFile);

export const route: Route = {
    path: '/user/:id/:routeParams?',
    categories: ['social-media'],
    view: ViewType.SocialMedia,
    example: '/twitter/user/_RSSHub',
    parameters: {
        id: 'username; in particular, if starts with +, it will be recognized as a unique ID',
        routeParams: 'extra parameters',
    },
    features: {
        requireConfig: [
            {
                name: 'TWITTER_AUTH_TOKEN',
                description: 'Preferred authenticated Twitter Web API token.',
                optional: true,
            },
            {
                name: 'TWITTER_THIRD_PARTY_API',
                description: 'Optional compatible third-party Twitter GraphQL API.',
                optional: true,
            },
            {
                name: 'TWITTER_CONSUMER_KEY',
                description: 'Optional Twitter Developer API consumer key.',
                optional: true,
            },
            {
                name: 'TWITTER_CONSUMER_SECRET',
                description: 'Optional Twitter Developer API consumer secret.',
                optional: true,
            },
        ],
        requirePuppeteer: false,
        antiCrawler: false,
        supportBT: false,
        supportPodcast: false,
        supportScihub: false,
    },
    name: 'User timeline',
    maintainers: ['DIYgod', 'yindaheng98', 'Rongronggg9', 'CaoMeiYouRen', 'pseudoyu'],
    handler,
    radar: [
        {
            source: ['x.com/:id'],
            target: '/user/:id',
        },
    ],
};

async function handler(ctx) {
    const id = ctx.req.param('id');
    const { count, include_replies, include_rts } = utils.parseRouteParams(ctx.req.param('routeParams'));
    const params = count ? { count } : {};

    let userInfo;
    let data;
    try {
        await api.init();
        userInfo = await api.getUser(id);
        data = await (include_replies ? api.getUserTweetsAndReplies(id, params) : api.getUserTweets(id, params));
    } catch (error) {
        logger.warn('Twitter authenticated API unavailable for @' + id + ', falling back to the public embedded timeline');
        logger.debug(error);
    }

    if (!userInfo || !Array.isArray(data) || data.length === 0) {
        const fallback = await embeddedTimeline(id, include_replies);
        userInfo = fallback.userInfo;
        data = fallback.tweets;
    }
    if (!include_rts) {
        data = utils.excludeRetweet(data);
    }
    if (count && count > 0) {
        data = data.slice(0, count);
    }

    const screenName = userInfo?.screen_name || id;
    const profileImageUrl = userInfo?.profile_image_url_https || userInfo?.profile_image_url || '';

    return {
        title: 'Twitter @' + (userInfo?.name || screenName),
        link: 'https://x.com/' + screenName,
        image: profileImageUrl.replace(/_normal(\.[a-z]+)(?:\?.*)?$/i, '$1'),
        description: userInfo?.description || '',
        item: utils.ProcessFeed(ctx, { data }),
        allowEmpty: true,
    };
}

async function embeddedTimeline(id: string, includeReplies: boolean) {
    if (id.startsWith('+')) {
        throw new Error('The public embedded timeline fallback requires a Twitter screen name');
    }
    const endpoint = new URL(
        'https://syndication.twitter.com/srv/timeline-profile/screen-name/' + encodeURIComponent(id)
    );
    endpoint.searchParams.set('showReplies', String(includeReplies));
    endpoint.searchParams.set('withReplies', String(includeReplies));
    // Twitter currently rate-limits Node/Undici fingerprints on this public endpoint,
    // while the same request through curl succeeds. Keep the process invocation fixed
    // and pass the encoded URL as one argument so user input never reaches a shell.
    const { stdout: html } = await execFileAsync('curl', [
        '--fail-with-body',
        '--silent',
        '--show-error',
        '--location',
        '--http1.1',
        '--compressed',
        '--max-time',
        '20',
        '--header',
        'Referer: https://platform.twitter.com/',
        '--header',
        'User-Agent: Mozilla/5.0',
        endpoint.toString(),
    ], {
        encoding: 'utf8',
        maxBuffer: 5 * 1024 * 1024,
    });
    const document = load(html);
    const nextDataText = document('#__NEXT_DATA__').text();
    if (!nextDataText) {
        throw new Error('Twitter embedded timeline returned no data for @' + id);
    }
    const nextData = JSON.parse(nextDataText);
    const pageProps = nextData?.props?.pageProps;
    const tweets = (pageProps?.timeline?.entries || [])
        .filter((entry) => entry?.type === 'tweet' && entry?.content?.tweet)
        .map((entry) => entry.content.tweet);
    const userInfo = tweets.find((tweet) => tweet?.user)?.user;
    if (!userInfo || tweets.length === 0) {
        throw new Error('Twitter embedded timeline returned no tweets for @' + id);
    }
    return { userInfo, tweets };
}
