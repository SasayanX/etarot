"use client"

type GrowthEventProperties = Record<string, string | number | boolean | null | undefined>

declare global {
  interface Window {
    dataLayer?: Array<Record<string, unknown> | IArguments>
    [key: `ga-disable-${string}`]: boolean
  }
}

const measurementId = process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID || ""
const consentKey = "analyticsOptIn"
const measuredEvents = new Set(["home_view", "fortune_start", "fortune_complete", "forlove_link_view", "forlove_link_click"])
export const analyticsConfigured = /^G-[A-Z0-9]+$/.test(measurementId)

export function analyticsEnabled() {
  try {
    return analyticsConfigured && typeof window !== "undefined" && localStorage.getItem(consentKey) === "true"
  } catch {
    return false
  }
}

export function setAnalyticsEnabled(enabled: boolean) {
  if (!analyticsConfigured) return
  try {
    localStorage.setItem(consentKey, String(enabled))
    window[`ga-disable-${measurementId}`] = !enabled
  } catch {
    window[`ga-disable-${measurementId}`] = true
    console.warn("利用状況の分析設定を保存できませんでした")
  }
}

// Google タグは arguments オブジェクトをコマンドとして読み取る。
function gtag(..._args: unknown[]) {
  window.dataLayer ??= []
  window.dataLayer.push(arguments)
}

function loadAnalytics() {
  if (document.getElementById("etarot-analytics")) return
  const script = document.createElement("script")
  script.id = "etarot-analytics"
  script.async = true
  script.referrerPolicy = "origin"
  script.src = `https://www.googletagmanager.com/gtag/js?id=${measurementId}`
  gtag("consent", "default", {
    analytics_storage: "granted", ad_storage: "denied", ad_user_data: "denied", ad_personalization: "denied",
  })
  gtag("js", new Date())
  gtag("config", measurementId, {
    send_page_view: false, allow_google_signals: false, allow_ad_personalization_signals: false,
    page_location: location.origin + location.pathname, page_referrer: "",
  })
  document.head.appendChild(script)
}

export function trackGrowthEvent(eventName: string, properties: GrowthEventProperties = {}) {
  if (typeof window === "undefined") return

  const payload = {
    event: eventName,
    ...properties,
    timestamp: new Date().toISOString(),
  }

  console.log("[growth-event]", payload)
  if (!analyticsConfigured) {
    window.dataLayer?.push(payload)
    return
  }
  if (!measuredEvents.has(eventName) || !analyticsEnabled()) return

  // 相談内容、カード、共有文、URLのクエリは送信しない。
  loadAnalytics()
  gtag("event", eventName, {
    send_to: measurementId,
    page_location: location.origin + location.pathname,
    ...(properties.type && { reading_type: properties.type }),
    ...(properties.destination && { destination: properties.destination }),
  })
}

export function incrementGrowthCounter(key: string) {
  if (typeof window === "undefined") return 0

  const currentValue = Number.parseInt(localStorage.getItem(key) || "0", 10) || 0
  const nextValue = currentValue + 1
  localStorage.setItem(key, nextValue.toString())
  return nextValue
}
