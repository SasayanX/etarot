import Image from "next/image"
import { Card, CardContent } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { trackGrowthEvent } from "@/utils/growth-events"

const LYDIA_IMAGE_SRC = "/lydia-reading-message.webp"
const LYDIA_URL = "https://protarot2.netlify.app/"
const FORLOVE_MEMBERS_URL = "https://fortunelovers.jp/#members"
const FORLOVE_GAME_URL = "https://card.fortunelovers.jp/?utm_source=e-tarot&utm_medium=app&utm_campaign=lydia_pilot"

interface LydiaMessageProps {
  className?: string
  showForLove?: boolean
}

export function LydiaMessage({ className, showForLove = false }: LydiaMessageProps) {
  return (
    <Card className={`bg-gray-900/70 border border-amber-500/60 ${className ?? ""}`}>
      <CardContent className="flex flex-col md:flex-row-reverse items-center gap-6 p-6">
        <div className="w-40 h-40 md:w-48 md:h-48 relative flex-shrink-0 md:ml-4">
          <Image
            src={LYDIA_IMAGE_SRC}
            alt="リディアのイラスト"
            fill
            sizes="(max-width: 768px) 160px, 192px"
            className="object-contain drop-shadow-[0_4px_12px_rgba(250,204,21,0.35)]"
            priority
          />
        </div>
        <div className="text-center md:text-left space-y-4 max-w-xl">
          <p className="text-amber-400 font-semibold text-lg flex items-center justify-center md:justify-start gap-2">
            <span role="img" aria-hidden="true">
              🔮
            </span>
            リディアからのひとこと
          </p>
          {showForLove && (
            <p className="text-sm text-purple-200">ForLoveのタロット担当・リディア</p>
          )}
          <p className="text-white text-lg leading-relaxed">「もっと深く占ってみたい場合は、私がしっかりみますね。」</p>
          <div className="flex flex-col items-center md:items-start gap-1">
            <Button
              className="bg-amber-400/90 hover:bg-amber-300 text-black font-semibold shadow-lg"
              onClick={() => {
                if (typeof window !== "undefined") {
                  const opened = window.open(LYDIA_URL, "_blank")
                  if (!opened) {
                    window.location.href = LYDIA_URL
                  }
                }
              }}
            >
              AI占い師リディアの本格鑑定へ
            </Button>
            {showForLove && (
              <div className="mt-2 flex flex-col items-center gap-1 md:items-start">
                {/* WebViewでは通常の遷移をAndroid側の外部ブラウザ処理に渡す。 */}
                <a
                  href={FORLOVE_MEMBERS_URL}
                  data-webview-safe
                  className="inline-flex min-h-10 items-center text-sm text-purple-200 underline underline-offset-4 hover:text-white"
                  onClick={() => trackGrowthEvent("forlove_link_click", { source: "daily_result", destination: "members" })}
                >
                  リディアと仲間を知る
                </a>
                <a
                  href={FORLOVE_GAME_URL}
                  data-webview-safe
                  className="inline-flex min-h-10 items-center text-sm text-purple-200 underline underline-offset-4 hover:text-white"
                  onClick={() => trackGrowthEvent("forlove_link_click", { source: "daily_result", destination: "card_memory" })}
                >
                  フォーラブカードメモリーを無料で遊ぶ
                </a>
              </div>
            )}
          </div>
        </div>
      </CardContent>
    </Card>
  )
}

