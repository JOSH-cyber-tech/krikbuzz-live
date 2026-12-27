import { describe, expect, it } from "vitest";
import { ballNumber } from "./format";
import type { Ball } from "./types";

const at = (over: number, ballInOver: number) => ({ over, ballInOver }) as Ball;

describe("ballNumber", () => {
  it("counts completed overs, matching the score: the first ball of the match is 0.1", () => {
    expect(ballNumber(at(1, 1))).toBe("0.1");
    expect(ballNumber(at(5, 4))).toBe("4.4");
    expect(ballNumber(at(20, 6))).toBe("19.6");
  });
});
