import type { DataItem, Route } from '@/types';
import { ViewType } from '@/types';
import got from '@/utils/got';

import weiboUtils from '../utils';

const sourceUrl = 'https://s.weibo.com/top/summary?cate=socialevent';
const apiUrl =
    'https://m.weibo.cn/api/container/getIndex?containerid=106003type%3D25%26t%3D3%26disable_hot%3D1%26filter_type%3Dsocial&title=%E5%BE%AE%E5%8D%9A%E8%A6%81%E9%97%BB&extparam=filter_type%3Dsocial%26mi_cid%3D100103%26pos%3D0_0%26c_type%3D30%26display_time%3D1540538388&luicode=10000011&lfid=231583';

export const route: Route = {
    path: '/search/news',
    categories: ['social-media', 'traditional-media'],
    view: ViewType.SocialMedia,
    example: '/weibo/search/news',
    features: {
        requireConfig: [
            {
                name: 'WEIBO_COOKIES',
                optional: true,
                description: '',
            },
        ],
        requirePuppeteer: true,
        antiCrawler: false,
        supportBT: false,
        supportPodcast: false,
        supportScihub: false,
    },
    radar: [
        {
            source: ['s.weibo.com/top/summary'],
            target: '/search/news',
        },
    ],
    name: '要闻',
    maintainers: ['pip-studio'],
    handler,
    url: sourceUrl,
};

async function handler() {
    const response = await weiboUtils.tryWithCookies(async (cookies, verifier) => {
        const result = await got({
            method: 'get',
            url: apiUrl,
            headers: {
                Referer: sourceUrl,
                Cookie: cookies,
                ...weiboUtils.apiHeaders,
            },
        });
        verifier(result);
        return result;
    });

    const cards = Array.isArray(response.data?.data?.cards) ? response.data.data.cards : [];
    const cardGroup = cards.flatMap((card) => (Array.isArray(card?.card_group) ? card.card_group : []));
    const seenTopics = new Set<string>();
    const items: DataItem[] = cardGroup
        .filter((item) => typeof item?.desc === 'string' && item.desc.trim())
        .flatMap((item) => {
            const title = item.desc.trim();
            const topic = title.replace(/^#+|#+$/g, '').trim();
            const topicKey = topic.toLocaleLowerCase('zh-CN').replace(/\s+/g, ' ');
            if (!topicKey || seenTopics.has(topicKey)) {
                return [];
            }
            seenTopics.add(topicKey);

            const link = `https://s.weibo.com/weibo?q=${encodeURIComponent(`#${topic}#`)}`;
            const heat = String(item.desc_extr ?? '').replaceAll(',', '').trim();
            const image = typeof item.pic === 'string' ? item.pic.trim() : '';

            return [{
                title,
                description: heat ? `${title}<br>热度：${heat}` : title,
                link,
                guid: `weibo-news:${topicKey}`,
                image: image || undefined,
                media: /^\d+(?:\.\d+)?$/.test(heat)
                    ? {
                          statistics: {
                              views: heat,
                          },
                      }
                    : undefined,
            }];
        });

    return {
        title: '微博要闻',
        link: sourceUrl,
        description: '微博社会要闻榜',
        language: 'zh-CN',
        ttl: 2,
        allowEmpty: false,
        item: items,
    };
}
