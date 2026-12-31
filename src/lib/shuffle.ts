/**
 * The numbers 0..count-1 in random order (Fisher–Yates). Quizzes show their
 * options in this order: the content files list the correct answer first.
 */
export function shuffledIndices(
  count: number,
  random: () => number = Math.random
): number[] {
  const order = Array.from({ length: count }, (_, i) => i);
  for (let i = count - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [order[i], order[j]] = [order[j], order[i]];
  }
  return order;
}
