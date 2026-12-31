import { test, expect, type Page } from "@playwright/test";
import { MainMenuPage } from "./pages/MainMenuPage";
import { WorldsPage } from "./pages/WorldsPage";

/** Slides from one atom to another. Labels are what a screen reader hears; nth picks among equals. */
async function slide(page: Page, from: [string, number?], to: [string, number?]) {
  // Atoms glide to their place after every move: wait until the picture stands still.
  const picture = () => page.getByTestId("parts-bench").innerHTML();
  let before = "";
  await expect
    .poll(async () => {
      const now = await picture();
      const still = now === before;
      before = now;
      return still;
    }, { intervals: [150] })
    .toBe(true);
  const centre = async ([label, nth = 0]: [string, number?]) => {
    const box = (await page.getByRole("button", { name: label, exact: true }).nth(nth).boundingBox())!;
    return [box.x + box.width / 2, box.y + box.height / 2] as const;
  };
  const a = await centre(from);
  const b = await centre(to);
  await page.mouse.move(...a);
  await page.mouse.down();
  await page.mouse.move(...b, { steps: 6 });
  await page.mouse.up();
}

test.describe("Advanced worlds", () => {
  test.beforeEach(async ({ page }) => {
    const menu = new MainMenuPage(page);
    await menu.goto();
    await menu.createProfile("Advanced");
    await menu.clickPlay();
  });

  test("ethanol: the isomer is explained, then the right structure wins", async ({ page }) => {
    const worlds = new WorldsPage(page);
    await worlds.selectWorld("Advanced: Molecules of Life");
    await worlds.selectMission("Build Ethanol");

    await page.getByRole("button", { name: "Add: Carbon" }).click();
    await page.getByRole("button", { name: "Add: Carbon" }).click();
    await page.getByRole("button", { name: "Add: Oxygen" }).click();
    // Oxygen in the middle: dimethyl ether.
    await slide(page, ["CH₄, bonds: 0"], ["H₂O, bonds: 0"]);
    await slide(page, ["CH₄, bonds: 0"], ["OH, bonds: 1"]);
    await page.getByRole("button", { name: "Check" }).click();
    await expect(page.getByText(/you built an isomer of Ethanol/)).toBeVisible();

    await page.getByRole("button", { name: "Undo" }).click();
    await slide(page, ["CH₄, bonds: 0"], ["CH₃, bonds: 1"]);
    await page.getByRole("button", { name: "Check" }).click();
    const quiz = page.getByRole("dialog", { name: /what makes ethanol an alcohol/i });
    await quiz.getByRole("button", { name: /OH group/ }).click();
    await quiz.getByRole("button", { name: "Continue" }).click();
    await expect(page.getByText("Mission Complete!")).toBeVisible();
  });

  test("atoms can be joined with the keyboard alone", async ({ page }) => {
    const worlds = new WorldsPage(page);
    await worlds.selectWorld("Advanced: Molecules of Life");
    await worlds.selectMission("Build Ethanol");
    await page.getByRole("button", { name: "Add: Carbon" }).press("Enter");
    await page.getByRole("button", { name: "Add: Oxygen" }).press("Enter");
    await page.getByRole("button", { name: "CH₄, bonds: 0" }).press("Enter");
    await page.getByRole("button", { name: "H₂O, bonds: 0" }).press("Enter");
    await expect(page.getByRole("button", { name: "CH₃, bonds: 1" })).toBeVisible();
    await expect(page.getByRole("button", { name: "OH, bonds: 1" })).toBeVisible();
  });

  test("sorting: swiped cards land in their group and wrong ones come back", async ({ page }) => {
    const worlds = new WorldsPage(page);
    await worlds.selectWorld("Advanced: Amino Acids");
    await worlds.selectMission("Essential or Not?");

    const card = (await page.getByTestId("sort-card").boundingBox())!;
    const middle = [card.x + card.width / 2, card.y + card.height / 2] as const;
    await page.mouse.move(...middle);
    await page.mouse.down();
    await page.mouse.move(middle[0] - card.width / 2.5, middle[1], { steps: 5 });
    await page.mouse.up();
    await expect(page.getByText("Card 2 of 20")).toBeVisible();

    for (let i = 2; i <= 20; i++) {
      await expect(page.getByText(`Card ${i} of 20`)).toBeVisible();
      await page.getByRole("button", { name: /^Nonessential/ }).click();
    }
    await page.getByRole("button", { name: "Check" }).click();
    await expect(page.getByText(/In the wrong group: (8|10)\./)).toBeVisible();
  });
});
