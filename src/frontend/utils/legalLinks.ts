/**
 * Denar privacy disclosure and third-party subscription legal addresses.
 *
 * Domestic (`cn`) and international (`global`) legal centers live here as one
 * source of truth so all client privacy notices and subscription sheets share
 * consistent URL resolution.
 */

export type LegalSite = 'cn' | 'global';

export type LegalSiteContext = Readonly<{
  region?: string;
  currency?: string;
  language?: string;
}>;

export const DENAR_PRIVACY_URL = 'https://github.com/alexxx123123/Denar-AI-Mobile/blob/denar-mobile-dev/PRIVACY.md';

export const CHERRY_LEGAL_LINKS = {
  cn: {
    legalCenter: 'https://cherryai.com.cn/legal',
    privacyPolicy: DENAR_PRIVACY_URL,
    termsOfService: 'https://cherryai.com.cn/legal/cherrystudio/terms',
    accountPrivacyPolicy: 'https://cherryai.com.cn/legal/cherrystudio/account-privacy',
    subscriptionTerms: 'https://cherryai.com.cn/legal/cherrystudio/subscription-terms',
    subscriptionQuotaDetails: 'https://cherryai.com.cn/subscription#plus-rates-title',
  },
  global: {
    legalCenter: 'https://cherryai.com/legal',
    privacyPolicy: DENAR_PRIVACY_URL,
    termsOfService: 'https://cherryai.com/legal/cherrystudio/terms',
    accountPrivacyPolicy: 'https://cherryai.com/legal/cherrystudio/account-privacy',
    subscriptionTerms: 'https://cherryai.com/legal/flash/subscription-terms',
    subscriptionQuotaDetails: 'https://cherryai.com/subscription/usage',
  },
} as const satisfies Record<LegalSite, Record<string, string>>;

export type LegalLinkKey = keyof (typeof CHERRY_LEGAL_LINKS)['cn'];

/** Resolves whether a surface should point to the domestic (`cn`) or `global` legal site. */
export function resolveLegalSite(context?: LegalSiteContext): LegalSite {
  const region = context?.region?.trim().toLowerCase();
  if (region) return region === 'cn' ? 'cn' : 'global';

  const currency = context?.currency?.trim().toUpperCase();
  if (currency === 'CNY') return 'cn';
  if (currency === 'USD') return 'global';

  const tag = context?.language?.trim().toLowerCase() ?? '';
  return tag === 'zh-cn' || /^zh-hans(?:-|$)/.test(tag) ? 'cn' : 'global';
}

/** Returns the Denar privacy URL or a third-party subscription legal URL for `key`. */
export function getLegalLinkUrl(key: LegalLinkKey, context?: LegalSiteContext): string {
  return CHERRY_LEGAL_LINKS[resolveLegalSite(context)][key];
}
