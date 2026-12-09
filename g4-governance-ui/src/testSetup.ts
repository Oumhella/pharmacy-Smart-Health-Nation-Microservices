import '@testing-library/jest-dom/vitest';

// jsdom has no scrolling; pages call window.scrollTo after actions.
window.scrollTo = (() => {}) as typeof window.scrollTo;
