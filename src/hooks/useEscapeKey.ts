import { useEffect, useRef } from 'react';

export function useEscapeKey(enabled: boolean, onEscape: () => void): void {
  const savedCallback = useRef(onEscape);
  savedCallback.current = onEscape;

  useEffect(() => {
    if (!enabled) {
      return;
    }
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        savedCallback.current();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [enabled]);
}
