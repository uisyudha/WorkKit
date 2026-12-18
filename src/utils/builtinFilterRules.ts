import type { FilterListEntry, FilterListId } from '../types';

export const TRUSTED_FILTER_LIST_DEFINITIONS: Record<
  FilterListId,
  Omit<FilterListEntry, 'enabled' | 'lastUpdated' | 'ruleCount' | 'status' | 'lastError'>
> = {
  easylist: {
    id: 'easylist',
    name: 'EasyList',
    description: 'Daftar filter utama untuk iklan banner, skrip jaringan iklan, pop-up, dan elemen halaman.',
    category: 'ads',
    sourceUrl: 'https://easylist.to/easylist/easylist.txt',
    version: 'bundled-core-2026.12',
  },
  easyprivacy: {
    id: 'easyprivacy',
    name: 'EasyPrivacy',
    description: 'Memblokir skrip pelacak analitik, piksel pelacakan, dan pengumpul telemetri pihak ketiga.',
    category: 'tracking',
    sourceUrl: 'https://easylist.to/easylist/easyprivacy.txt',
    version: 'bundled-core-2026.12',
  },
  'adguard-base': {
    id: 'adguard-base',
    name: 'AdGuard Base Filter',
    description: 'Aturan lanjutan untuk iklan dinamis, AdSpyglass, overlay agresif, pop-under, dan iklan video.',
    category: 'ads',
    sourceUrl: 'https://filters.adtidy.org/extension/ublock/filters/2.txt',
    version: 'bundled-core-2026.12',
  },
  'adguard-tracking': {
    id: 'adguard-tracking',
    name: 'AdGuard Tracking Protection',
    description: 'Proteksi privasi ketat terhadap beacon, CNAME/telemetry tracker, dan fingerprinting.',
    category: 'tracking',
    sourceUrl: 'https://filters.adtidy.org/extension/ublock/filters/3.txt',
    version: 'bundled-core-2026.12',
  },
  'peter-lowe': {
    id: 'peter-lowe',
    name: "Peter Lowe's Ad & Tracking List",
    description: 'Daftar host ringkas berkinerja tinggi untuk server iklan dan pelacakan lintas situs.',
    category: 'hosts',
    sourceUrl:
      'https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=0&mimetype=plaintext',
    version: 'bundled-core-2026.12',
  },
};

export const TRUSTED_FILTER_LIST_HOSTS = new Set([
  'easylist.to',
  'filters.adtidy.org',
  'pgl.yoyo.org',
]);

export const BUNDLED_FILTER_RULES_BY_LIST: Record<FilterListId, string> = {
  easylist: `! Title: EasyList (Bundled Core)
! Version: bundled-core-2026.12
||doubleclick.net^$third-party
||googlesyndication.com^$third-party
||googleadservices.com^$third-party
||adservice.google.com^$third-party
||adtrafficquality.google^$third-party
||2mdn.net^$third-party
||imasdk.googleapis.com^$script,subdocument,third-party
||adnxs.com^$third-party
||adsrvr.org^$third-party
||criteo.com^$third-party
||criteo.net^$third-party
||rubiconproject.com^$third-party
||pubmatic.com^$third-party
||openx.net^$third-party
||taboola.com^$third-party
||outbrain.com^$third-party
||mgid.com^$third-party
||adskeeper.com^$third-party
||revcontent.com^$third-party
||teads.tv^$third-party
||smartadserver.com^$third-party
||media.net^$third-party
||amazon-adsystem.com^$third-party
||serving-sys.com^$third-party
||yieldmo.com^$third-party
||sharethrough.com^$third-party
||casalemedia.com^$third-party
||contextweb.com^$third-party
||bidswitch.net^$third-party
||advertising.com^$third-party
||adform.net^$third-party
||zemanta.com^$third-party
||buysellads.com^$third-party
||carbonads.net^$third-party
||cdn.carbonads.com^$third-party
/pagead/js/adsbygoogle.js$script,third-party
/pagead/managed/js/$script
/adserver/*$script,subdocument,image
/ads/banner/*$image,subdocument,script
/ads/pop*$script,subdocument,popup
/ads/vast*$xmlhttprequest,other
/ads/vmap*$xmlhttprequest,other
/preroll*$media,xmlhttprequest,script
/outstream*$script,media
/get_midroll_info*$xmlhttprequest
/youtubei/v1/player/ad_break*$xmlhttprequest,important
||youtube.com/api/stats/ads*$xmlhttprequest
||youtube.com/pagead/*$script,xmlhttprequest,image
||youtube.com/ptracking*$xmlhttprequest
@@||challenges.cloudflare.com^$important
@@||accounts.google.com^$important
@@||www.google.com/recaptcha/^$important
@@||checkout.stripe.com^$important
@@||js.stripe.com^$important
@@||app.sandbox.midtrans.com^$important
@@||app.midtrans.com^$important
##.adsbygoogle
##ins.adsbygoogle
##.ad-banner
##.ad-container
##.ad-wrapper
##.ad-slot
##.ad-box
##.ad-overlay
##.popup-ad
##.popunder-overlay
##.sticky-ad
##.floating-ad
##[data-ad-slot]
##[data-ad-client]
##[data-google-query-id]
##iframe[src*="doubleclick.net"]
##iframe[src*="googlesyndication.com"]
##iframe[src*="adnxs.com"]
##iframe[id^="google_ads_iframe"]
youtube.com###player-ads
youtube.com###masthead-ad
youtube.com##ytd-ad-slot-renderer
youtube.com##ytd-banner-promo-renderer
youtube.com##.ytp-ad-module
youtube.com##.ytp-ad-overlay-container
github.com#@#.ad-slot
`,

  easyprivacy: `! Title: EasyPrivacy (Bundled Core)
! Version: bundled-core-2026.12
||google-analytics.com^$third-party
||ssl.google-analytics.com^$third-party
||googletagmanager.com^$third-party
||scorecardresearch.com^$third-party
||quantserve.com^$third-party
||histats.com^$third-party
||amung.us^$third-party
||hotjar.com^$third-party
||hotjar.io^$third-party
||mouseflow.com^$third-party
||fullstory.com^$third-party
||mixpanel.com^$third-party
||amplitude.com^$third-party
||segment.io^$third-party
||segment.com^$third-party
||heapanalytics.com^$third-party
||clarity.ms^$third-party
||omtrdc.net^$third-party
||demdex.net^$third-party
||krxd.net^$third-party
||bluekai.com^$third-party
||rlcdn.com^$third-party
||tapad.com^$third-party
||branch.io^$third-party
||appsflyer.com^$third-party
||adjust.com^$third-party
||bat.bing.com^$third-party
||ct.pinterest.com^$third-party
||analytics.tiktok.com^$third-party
||pixel.facebook.com^$third-party
||connect.facebook.net/signals/$script,third-party
||mc.yandex.ru^$third-party
||yandex.ru/metrika/$script,image,xmlhttprequest
||stats.wp.com^$third-party
/pixel.gif?$image,third-party
/beacon.js$script,third-party
/analytics.js$script,third-party
/gtag/js?$script,third-party
/collect?v=$image,ping,xmlhttprequest,third-party
`,

  'adguard-base': `! Title: AdGuard Base Filter (Bundled Core)
! Version: bundled-core-2026.12
||adspyglass.com^$important
||a.adspyglass.com^$important
||cdn.adspyglass.com^$important
||popads.net^$important
||c1.popads.net^$important
||c2.popads.net^$important
||popcash.net^$important
||propellerads.com^$important
||propellerclick.com^$important
||propush.me^$important
||monetag.com^$important
||alwingulla.com^$important
||thaudray.com^$important
||gloaphoo.com^$important
||dolohen.com^$important
||galaksion.com^$important
||evadav.com^$important
||richads.com^$important
||adsterra.com^$important
||highperformanceformat.com^$important
||effectivegatecpm.com^$important
||exoclick.com^$important
||exosrv.com^$important
||magsrv.com^$important
||realsrv.com^$important
||adtng.com^$important
||juicyads.com^$important
||trafficjunky.net^$important
||trafficjunky.com^$important
||trafficstars.com^$important
||ero-advertising.com^$important
||onclickalgo.com^$important
||onclickperformance.com^$important
||usrpubtrk.com^$important
||betteradsystem.com^$important
||acscdn.com^$important
||acint.net^$important
||tsyndicate.com^$important
||clickadu.com^$important
||hilltopads.net^$important
||bidgear.com^$important
||clksite.com^$important
||ad-maven.com^$important
||admaven.com^$important
||adcash.com^$important
||liveadexchanger.com^$important
||pushub.net^$important
||notifpush.com^$important
||adsco.re^$important
/popunder.js$script,important
/popunder.html$subdocument,popup,important
/click.php?*$subdocument,popup,third-party
/afu.php?*$script,subdocument,popup,important
/apu.php?*$script,subdocument,popup,important
/zone?id=$script,subdocument,xmlhttprequest
/vast.xml$xmlhttprequest,other
##[data-adspyglass]
##[class*="adspyglass"]
##[id*="adspyglass"]
##[data-zone-id]
##iframe[src*="adsterra"]
##iframe[src*="exoclick"]
##iframe[src*="magsrv"]
##iframe[src*="highperformanceformat"]
##iframe[src*="effectivegatecpm"]
##iframe[src*="adspyglass"]
##div[id^="container-"][class*="pop"]
`,

  'adguard-tracking': `! Title: AdGuard Tracking Protection (Bundled Core)
! Version: bundled-core-2026.12
||fingerprintjs.com^$third-party
||fpjs.io^$third-party
||fpcdn.io^$third-party
||sentry-cdn.com^$third-party
||bugsnag.com^$third-party
||datadoghq-browser-agent.com^$third-party
||nr-data.net^$third-party
||js-agent.newrelic.com^$third-party
||logrocket.io^$third-party
||trackjs.com^$third-party
||mxpnl.com^$third-party
||rudderlabs.com^$third-party
||posthog.com^$third-party
||doubleverify.com^$third-party
||moatads.com^$third-party
||adsafeprotected.com^$third-party
||casalemedia.com^$ping,third-party
||bidr.io^$third-party
||crwdcntrl.net^$third-party
||eyeota.net^$third-party
||liadm.com^$third-party
||idsync.rlcdn.com^$third-party
||pixel.rubiconproject.com^$third-party
||pixel.advertising.com^$third-party
||match.adsrvr.org^$third-party
||sync.outbrain.com^$third-party
||trc.taboola.com^$third-party
||sp.analytics.yahoo.com^$third-party
/telemetry/collect$ping,xmlhttprequest,third-party
/api/v1/track$ping,xmlhttprequest,third-party
/fp.min.js$script,third-party
`,

  'peter-lowe': `! Title: Peter Lowe's Ad and Tracking Server List (Bundled Core)
! Version: bundled-core-2026.12
||1rx.io^
||33across.com^
||360yield.com^
||adblade.com^
||adcolony.com^
||addthis.com^
||adhigh.net^
||adkernel.com^
||adroll.com^
||adtechus.com^
||agkn.com^
||appnexus.com^
||atdmt.com^
||bidtheatre.com^
||chartbeat.com^
||chartbeat.net^
||connexity.net^
||dotomi.com^
||everesttech.net^
||fastclick.net^
||flashtalking.com^
||gemius.pl^
||imrworldwide.com^
||inmobi.com^
||mathtag.com^
||mediaplex.com^
||nexac.com^
||owneriq.net^
||rfihub.com^
||serving-sys.com^
||simpli.fi^
||skimresources.com^
||smartclip.net^
||spotxchange.com^
||tidaltv.com^
||tribalfusion.com^
||turn.com^
||undertone.com^
||viglink.com^
||yieldlab.net^
`,
};
