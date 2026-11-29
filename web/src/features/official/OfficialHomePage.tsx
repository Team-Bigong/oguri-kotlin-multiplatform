import React from "react"
import { enableWebsiteAnalytics } from "../acquisition/websiteAnalytics"
import { StoreButtons } from "./components/StoreButtons"
import {
  featureItems,
  frequentlyAskedQuestions,
  previewItems,
  privacyPolicyUrl,
  suggestionFormUrl,
  termsOfServiceUrl
} from "./data/officialContent"
import "./official.css"

export const OfficialHomePage = (): React.JSX.Element => {
  React.useEffect(() => enableWebsiteAnalytics("official"), [])
  return (
    <div className="landingPage">
      <header className="topNavigationBar">
        <div className="contentContainer topNavigationRow">
          <p className="brandTitle">
            <img src="/assets/official/app-icon.png" alt="" className="brandIconImage" />
            <span className="brandTitleText">오구리</span>
          </p>
          <nav className="topNavigationLinks">
            <a href="#features">기능</a>
            <a href="#preview">미리보기</a>
            <a href="#download">다운로드</a>
          </nav>
          <StoreButtons className="storeButtonsCompact" />
        </div>
      </header>

      <section className="heroSection">
        <div className="heroGlowBall heroGlowBallLeft" />
        <div className="heroGlowBall heroGlowBallRight" />
        <div className="contentContainer heroGrid">
          <div className="heroCopyWrap">
            <p className="heroEyebrow">연차 조합의 기술</p>
            <h1 className="heroTitle">
              이번엔 이렇게
              <br />
              쉬어볼까요?
            </h1>
            <p className="heroDescription">
              연차를 가장 알차게 쓰는 방법부터
              <br />
              지금 가기 좋은 여행지까지,
              <br />
              부담 없이 이어서 보여줘요
            </p>
            <div className="heroBulletWrap">
              <span>연차 조합 추천</span>
              <span>지금 가기 좋은 여행지</span>
              <span>저장하고 다시 보기</span>
            </div>
            <StoreButtons className="storeButtonsOnDark" />
          </div>

          <div className="heroVisualWrap">
            <img className="heroDeviceCard heroDeviceCardBack" src="/assets/official/screenshots/hero-back-card.png" alt="오구리 히어로 뒤 카드" />
            <img className="heroDeviceCard heroDeviceCardFront" src="/assets/official/screenshots/home-screen.png" alt="오구리 홈 화면" />
          </div>
        </div>
      </section>

      <section className="highlightBandSection">
        <div className="contentContainer">
          <p>
            이 조합, 오구리만 알고 있었어요.
            <br />
            이번 연차, 더 아깝지 않게 쉬어보세요.
          </p>
        </div>
      </section>

      <section className="featureSection" id="features">
        <div className="contentContainer">
          <div className="sectionHeader">
            <p className="sectionEyebrow">CORE FLOW</p>
            <h2 className="sectionTitle">복잡하지 않게, 한 흐름으로</h2>
            <p className="sectionDescription">
              추천부터 저장까지
              <br />
              필요한 순서대로 이어져요
            </p>
          </div>
          <div className="featureGrid">
            {featureItems.map((featureItem, index) => (
              <article className="featureCard" key={featureItem.title}>
                <p className="featureIndex">0{index + 1}</p>
                <h3>{featureItem.title}</h3>
                <p>{featureItem.description}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="previewSection" id="preview">
        <div className="contentContainer previewSectionInner">
          <div className="previewCopyWrap">
            <p className="sectionEyebrow">APP PREVIEW</p>
            <h2 className="sectionTitle">화면 미리보기</h2>
            <p className="sectionDescription">
              연차 조합 확인부터 저장까지
              <br />
              한 흐름으로 이어서 사용할 수 있어요
            </p>
          </div>
          <div className="previewGrid">
            {previewItems.map((previewItem) => (
              <article className="previewCard" key={previewItem.title}>
                <img src={previewItem.imagePath} alt={`${previewItem.title} 화면`} />
                <div className="previewMetaWrap">
                  <p className="previewTitle">{previewItem.title}</p>
                  <p className="previewSubtitle">{previewItem.subtitle}</p>
                </div>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="questionSection">
        <div className="contentContainer questionSectionInner">
          <div className="questionCopyWrap">
            <p className="sectionEyebrow">FAQ</p>
            <h2 className="sectionTitle">자주 묻는 질문</h2>
          </div>
          <div className="questionListWrap">
            {frequentlyAskedQuestions.map((frequentlyAskedQuestion) => (
              <details key={frequentlyAskedQuestion.question}>
                <summary>{frequentlyAskedQuestion.question}</summary>
                <p>{frequentlyAskedQuestion.answer}</p>
              </details>
            ))}
          </div>
        </div>
      </section>

      <section className="callToActionSection" id="download">
        <div className="contentContainer">
          <div className="callToActionPanel">
            <h2>딱 맞는 휴식 조합, 오구리에서 시작해보세요</h2>
            <p>
              앱에서 더 자세한 추천과
              <br />
              저장 기능을 바로 확인할 수 있어요
            </p>
            <StoreButtons className="storeButtonsOnBright" />
          </div>
        </div>
      </section>

      <footer className="footerSection">
        <div className="contentContainer footerRow">
          <div className="footerBrandWrap">
            <img src="/assets/official/app-icon.png" alt="" className="footerBrandIconImage" />
            <div className="footerBrandTextWrap">
              <p className="footerBrandTitle">오구리</p>
              <p className="footerBrandSubTitle">연차 조합의 기술</p>
            </div>
          </div>
          <div className="footerLinkRow">
            <a href={termsOfServiceUrl} target="_blank" rel="noreferrer">서비스 이용약관</a>
            <a href={privacyPolicyUrl} target="_blank" rel="noreferrer">개인정보 처리방침</a>
            <a href={suggestionFormUrl} target="_blank" rel="noreferrer">건의하기</a>
          </div>
        </div>
      </footer>
    </div>
  )
}
