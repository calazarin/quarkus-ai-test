import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { maskPhone } from "./phone-mask.ts";

describe("maskPhone: formats as the person types (S13)", () => {
  const steps: [string, string][] = [
    ["", ""],
    ["1", "(1"],
    ["11", "(11"],
    ["119", "(11) 9"],
    ["11999", "(11) 999"],
    ["119999988", "(11) 99999-88"],
    ["11999998888", "(11) 99999-8888"],
  ];
  for (const [typed, shown] of steps) {
    it(`shows ${JSON.stringify(typed)} as ${JSON.stringify(shown)}`, () => {
      assert.equal(maskPhone(typed).value, shown);
    });
  }

  it("leaves a formatted number as it is", () => {
    assert.equal(maskPhone("(11) 99999-8888").value, "(11) 99999-8888");
  });

  it("drops letters and separators it does not use", () => {
    assert.equal(maskPhone("11a9.9-x").value, "(11) 99");
  });

  it("keeps at most 11 digits", () => {
    assert.equal(maskPhone("119999988889999").value, "(11) 99999-8888");
  });

  it("drops a +55 country code once the number has more than 11 digits", () => {
    assert.equal(maskPhone("5511999998888").value, "(11) 99999-8888");
    assert.equal(maskPhone("+55 11 99999-8888").value, "(11) 99999-8888");
  });

  it("keeps 55 as a DDD while the number has 11 digits or fewer", () => {
    assert.equal(maskPhone("55999998888").value, "(55) 99999-8888");
  });

  it("shows nothing for input without digits", () => {
    assert.equal(maskPhone("   ").value, "");
    assert.equal(maskPhone("()-").value, "");
  });
});

describe("maskPhone: caret", () => {
  it("keeps the caret after the digit it was after", () => {
    // Caret after "(11": before the closing parenthesis.
    assert.equal(maskPhone("(11) 99999-8888", 3).caret, 3);
  });

  it("moves the caret past a digit typed in the middle", () => {
    // "7" typed after "(11": the new digit is shown at index 5, the caret goes after it.
    assert.deepEqual(maskPhone("(117) 99999-8888", 4), { value: "(11) 79999-9888", caret: 6 });
  });

  it("puts the caret at the start when no digit precedes it", () => {
    assert.equal(maskPhone("(11) 99999-8888", 0).caret, 0);
  });

  it("puts the caret at the end when it was at the end", () => {
    const masked = maskPhone("119");
    assert.equal(masked.caret, masked.value.length);
  });
});
