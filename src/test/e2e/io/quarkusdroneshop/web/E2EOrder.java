package io.quarkusdroneshop.web;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.*;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * トップの商品カードから、1 件注文する。
 * 見積りが有効な環境ではカードのボタンが「見積り」になるので、見積り画面から注文する。
 */
final class E2EOrder {
  private static final String NAME = "nmushino@redhat.com";

  private E2EOrder() {
  }

  static void run(String productId) {
    try (Playwright playwright = Playwright.create()) {
      Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
      Page page = browser.newContext().newPage();
      order(page, System.getProperty("app.url", "http://localhost:8080"), productId);
      page.close();
    }
  }

  static void order(Page page, String appUrl, String productId) {
    page.navigate(appUrl + "/");
    page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("ドローンを選ぶ")).first().click();
    // Pro の商品は、Pro のタブの中にある
    if (productId.contains("Pro")) {
      page.locator("a[data-target='#series-pro']").click();
    }
    Locator estimate = page.locator(".ds-card-foot a[href='/configure?base=" + productId + "']");
    Locator addToCart = page.locator(".ds-card-foot button[data-whatever='" + productId + "']");
    estimate.or(addToCart).waitFor();
    if (estimate.count() > 0) {
      orderFromEstimate(page, estimate);
    } else {
      orderFromCart(page, addToCart);
    }
  }

  private static void orderFromEstimate(Page page, Locator estimate) {
    estimate.click();
    // 部品カタログが表示される前は、手順のボタンを押しても効かない
    page.locator(".cfg-hero.selected").waitFor();
    page.locator(".cfg-steps li[data-step='4'] button").click();
    page.locator("#build_form #name").fill(NAME);
    // 部品カタログと見積りが届くまで、ボタンは押せない (click は押せるようになるのを待つ)
    page.locator("#submit").click();
    assertThat(page.locator("#result.alert-success")).isVisible();
  }

  private static void orderFromCart(Page page, Locator addToCart) {
    addToCart.click();
    page.locator("#myModal").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
    page.locator("#item_form #name").fill(NAME);
    page.locator("#item_form button[type='submit']").click();
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("注文する")).click();
  }
}
