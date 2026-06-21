import { useEffect, useState } from "react";

// Echoes `value` back only after it has stayed unchanged for `delayMs`.
export default function useDebounce(value, delayMs = 300) {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setSettled(value), delayMs);
    return () => clearTimeout(timer);
  }, [value, delayMs]);
  return settled;
}
