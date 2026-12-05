package com.ytprolite.app.adblock

import android.net.Uri
import android.webkit.WebResourceResponse
import com.ytprolite.app.data.AdBlockConfig
import java.io.ByteArrayInputStream

object AdBlockEngine {

    private val BLOCKED_HOSTS = setOf(
        "googleads.g.doubleclick.net",
        "ad.doubleclick.net",
        "static.doubleclick.net",
        "pubads.g.doubleclick.net",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "www.googleadservices.com",
        "adservice.google.com",
        "adservice.google.co.in",
        "partner.googleadservices.com",
        "s0.2mdn.net",
        "fundingchoicesmessages.google.com"
    )

    private val BLOCKED_PATH_MARKERS = listOf(
        "/pagead/",
        "/ptracking",
        "/api/stats/ads",
        "/api/stats/atr",
        "/get_midroll_info",
        "/youtubei/v1/log_event",
        "ad_break",
        "adformat=",
        "adunit=",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com"
    )

    /**
     * Method 1: Network-level Ad Request Blocker
     */
    fun shouldBlockUrl(url: String, cfg: AdBlockConfig): Boolean {
        if (!cfg.method1Network) return false
        val lower = url.lowercase()
        val host = runCatching { Uri.parse(lower).host.orEmpty() }.getOrDefault("")
        if (BLOCKED_HOSTS.any { host == it || host.endsWith(".$it") }) return true
        return BLOCKED_PATH_MARKERS.any { lower.contains(it) }
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    /**
     * Builds combined injection script for Methods 2, 3, 4, and 5
     * plus live Subscriptions Blue-Dot, Live & Reply DOM monitoring.
     */
    fun buildInjectionScript(cfg: AdBlockConfig, profileName: String): String {
        val safeProfile = profileName.replace("\\", "\\\\").replace("'", "\\'")
        val sb = StringBuilder()
        sb.append("(function() {\n")
        sb.append("  const PROFILE_NAME = '$safeProfile';\n")
        sb.append("  window.__ytProProfile = PROFILE_NAME;\n")

        // Method 2: CSS Cosmetic Hider
        if (cfg.method2Css) {
            sb.append("""
                if (!document.getElementById('ytpro-adblock-css')) {
                  const style = document.createElement('style');
                  style.id = 'ytpro-adblock-css';
                  style.textContent = `
                    ytm-promoted-sparkles-web-renderer,
                    ytm-promoted-video-renderer,
                    ytm-companion-ad-renderer,
                    ytm-statement-banner-renderer,
                    ytm-ad-slot-renderer,
                    ad-slot-renderer,
                    .ad-container,
                    .video-ads,
                    .ytp-ad-module,
                    .ytp-ad-overlay-container,
                    .ytp-ad-text-overlay,
                    .ytm-mealbar-promo-renderer,
                    ytm-reel-shelf-renderer[is-ad],
                    [layout*="display-ad"],
                    #player-ads,
                    #masthead-ad {
                      display: none !important;
                      visibility: hidden !important;
                      height: 0 !important;
                      max-height: 0 !important;
                    }
                  `;
                  (document.head || document.documentElement).appendChild(style);
                }
            """.trimIndent())
            sb.append("\n")
        }

        // Method 4: Player JSON / Fetch Ad-Slot Stripper
        if (cfg.method4JsonPatch) {
            sb.append("""
                if (!window.__ytProFetchPatched) {
                  window.__ytProFetchPatched = true;
                  const stripAds = (obj) => {
                    if (!obj || typeof obj !== 'object') return obj;
                    if (obj.adPlacements) obj.adPlacements = [];
                    if (obj.playerAds) obj.playerAds = [];
                    if (obj.adSlots) obj.adSlots = [];
                    if (obj.adBreakHeartbeatParams) delete obj.adBreakHeartbeatParams;
                    return obj;
                  };
                  try {
                    if (window.ytInitialPlayerResponse) {
                      stripAds(window.ytInitialPlayerResponse);
                    }
                  } catch (e) {}
                  const origFetch = window.fetch;
                  window.fetch = async function(...args) {
                    const url = (typeof args[0] === 'string') ? args[0] : (args[0] && args[0].url) || '';
                    if (url.includes('/pagead/') || url.includes('/api/stats/ads') || url.includes('doubleclick')) {
                      if (window.YTProBridge) window.YTProBridge.onAdBlocked('Method4-Fetch');
                      return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
                    }
                    const resp = await origFetch.apply(this, args);
                    if (url.includes('/youtubei/v1/player') || url.includes('/youtubei/v1/next')) {
                      try {
                        const clone = resp.clone();
                        const data = await clone.json();
                        stripAds(data);
                        return new Response(JSON.stringify(data), {
                          status: resp.status,
                          statusText: resp.statusText,
                          headers: resp.headers
                        });
                      } catch (e) {
                        return resp;
                      }
                    }
                    return resp;
                  };
                }
            """.trimIndent())
            sb.append("\n")
        }

        // Method 3: Video Ad Auto-Skip & Fast-Forward Engine
        if (cfg.method3AutoSkip) {
            sb.append("""
                if (!window.__ytProSkipLoop) {
                  window.__ytProSkipLoop = setInterval(() => {
                    try {
                      const player = document.querySelector('.html5-video-player');
                      const video = document.querySelector('video');
                      const isAd = (player && (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting')))
                                   || document.querySelector('.ytp-ad-player-overlay, .ytp-ad-preview-container, .ytp-ad-skip-button-modern');
                      if (isAd && video) {
                        video.muted = true;
                        if (isFinite(video.duration) && video.duration > 0 && video.currentTime < video.duration - 0.1) {
                          video.currentTime = video.duration;
                        }
                        video.playbackRate = 16;
                        const skipBtn = document.querySelector(
                          '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button[id*="skip"]'
                        );
                        if (skipBtn) skipBtn.click();
                        if (window.YTProBridge) window.YTProBridge.onAdBlocked('Method3-Skip');
                      } else if (video && video.playbackRate > 4) {
                        video.playbackRate = 1;
                      }
                    } catch (e) {}
                  }, 250);
                }
            """.trimIndent())
            sb.append("\n")
        }

        // Method 5: Anti-Adblock Popup & Overlay Killer
        if (cfg.method5PopupKiller) {
            sb.append("""
                if (!window.__ytProPopupObserver) {
                  window.__ytProPopupObserver = new MutationObserver(() => {
                    try {
                      document.querySelectorAll(
                        'ytm-mealbar-promo-renderer, .ytp-ad-overlay-close-button, tp-yt-paper-dialog'
                      ).forEach(el => {
                        const txt = (el.innerText || '').toLowerCase();
                        if (txt.includes('ad blocker') || txt.includes('youtube premium') || el.classList.contains('ytp-ad-overlay-close-button')) {
                          el.remove();
                          if (window.YTProBridge) window.YTProBridge.onAdBlocked('Method5-Popup');
                        }
                      });
                    } catch (e) {}
                  });
                  if (document.body) {
                    window.__ytProPopupObserver.observe(document.body, { childList: true, subtree: true });
                  }
                }
            """.trimIndent())
            sb.append("\n")
        }

        // Background Playback visibility spoof
        if (cfg.backgroundPlay) {
            sb.append("""
                if (!window.__ytProBgPlay) {
                  window.__ytProBgPlay = true;
                  try {
                    Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
                    document.addEventListener('visibilitychange', e => e.stopImmediatePropagation(), true);
                  } catch (e) {}
                }
            """.trimIndent())
            sb.append("\n")
        }

        // Live In-Page Scanner for Blue Dot ("Online/Active"), Live Badges, & Comment Replies
        sb.append("""
            if (!window.__ytProEventScanner) {
              window.__ytProEventScanner = true;
              window.__ytProSeenEvents = window.__ytProSeenEvents || new Set();
              setInterval(() => {
                try {
                  if (!window.YTProBridge) return;

                  document.querySelectorAll('ytm-channel-list-sub-menu-avatar-renderer, .channel-list-sub-menu-avatar').forEach(node => {
                    const nameEl = node.querySelector('.channel-title, span, a');
                    const chName = (nameEl && (nameEl.getAttribute('aria-label') || nameEl.innerText || '')).trim();
                    if (!chName) return;
                    const hasBlueDot = node.querySelector('.new-content-dot, [class*="unread"], [class*="blue-dot"], .yt-spec-avatar-shape--live-ring') !== null
                                       || (node.innerHTML || '').includes('new-content');
                    const isLive = (node.innerHTML || '').toLowerCase().includes('live');
                    if (isLive) {
                      const key = 'live:' + PROFILE_NAME + ':' + chName;
                      if (!window.__ytProSeenEvents.has(key)) {
                        window.__ytProSeenEvents.add(key);
                        window.YTProBridge.onChannelLive(chName, PROFILE_NAME);
                      }
                    } else if (hasBlueDot) {
                      const key = 'dot:' + PROFILE_NAME + ':' + chName;
                      if (!window.__ytProSeenEvents.has(key)) {
                        window.__ytProSeenEvents.add(key);
                        window.YTProBridge.onChannelBlueDot(chName, PROFILE_NAME);
                      }
                    }
                  });

                  document.querySelectorAll('ytm-notification-renderer, .notification-renderer').forEach(item => {
                    const txt = (item.innerText || '').trim();
                    if (!txt) return;
                    const lower = txt.toLowerCase();
                    if (lower.includes('replied') || lower.includes('reply') || lower.includes('जवाब')) {
                      const key = 'reply:' + PROFILE_NAME + ':' + txt.slice(0, 60);
                      if (!window.__ytProSeenEvents.has(key)) {
                        window.__ytProSeenEvents.add(key);
                        const channelGuess = txt.split(' ')[0] || 'Channel';
                        window.YTProBridge.onCommentReply(channelGuess, PROFILE_NAME, txt.slice(0, 140));
                      }
                    }
                  });
                } catch (e) {}
              }, 6000);
            }
        """.trimIndent())

        sb.append("\n})();")
        return sb.toString()
    }

    /**
     * Injects an instant reply into the currently open YouTube mobile comment/reply box.
     */
    fun buildQuickReplyScript(replyText: String): String {
        val escaped = replyText
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "\\n")
        return """
            (function() {
              try {
                let input = document.querySelector('textarea.comment-simplebox-text, textarea[placeholder], div[contenteditable="true"]');
                if (!input) {
                  const trigger = document.querySelector(
                    'button[aria-label*="Reply"], button[aria-label*="reply"], .comment-simplebox-placeholder, ytm-comment-simplebox-renderer'
                  );
                  if (trigger) trigger.click();
                }
                setTimeout(() => {
                  const box = document.querySelector('textarea.comment-simplebox-text, textarea[placeholder], div[contenteditable="true"]');
                  if (!box) {
                    if (window.YTProBridge) window.YTProBridge.onQuickReplyStatus(false, 'Pehle kisi video ka Comment ya Reply box kholein');
                    return;
                  }
                  box.focus();
                  if (box.tagName === 'TEXTAREA' || box.tagName === 'INPUT') {
                    const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set;
                    if (setter) setter.call(box, '$escaped'); else box.value = '$escaped';
                    box.dispatchEvent(new Event('input', { bubbles: true }));
                    box.dispatchEvent(new Event('change', { bubbles: true }));
                  } else {
                    box.innerText = '$escaped';
                    box.dispatchEvent(new Event('input', { bubbles: true }));
                  }
                  setTimeout(() => {
                    const sendBtn = document.querySelector(
                      'button[aria-label*="Comment"], button[aria-label*="Reply"], button[aria-label*="Send"], .comment-simplebox-submit button'
                    );
                    if (sendBtn && !sendBtn.disabled) {
                      sendBtn.click();
                      if (window.YTProBridge) window.YTProBridge.onQuickReplyStatus(true, 'Reply bhej diya gaya!');
                    } else {
                      if (window.YTProBridge) window.YTProBridge.onQuickReplyStatus(true, 'Reply box me type ho gaya - Send tap karein');
                    }
                  }, 300);
                }, 400);
              } catch (e) {
                if (window.YTProBridge) window.YTProBridge.onQuickReplyStatus(false, 'Reply error: ' + e.message);
              }
            })();
        """.trimIndent()
    }
}
