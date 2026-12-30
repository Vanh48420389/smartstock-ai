import { useEffect, useState } from 'react';
import { animate, useMotionValue, useReducedMotion } from 'framer-motion';

export interface AnimatedNumberProps {
  value: number;
  format?: (val: number) => string;
  duration?: number;
  className?: string;
}

export function AnimatedNumber({
  value,
  format = (val) => Math.round(val).toLocaleString('vi-VN'),
  duration = 0.75,
  className,
}: AnimatedNumberProps) {
  const prefersReducedMotion = useReducedMotion();
  const motionVal = useMotionValue(0);
  const [display, setDisplay] = useState<string>(() => format(prefersReducedMotion ? value : 0));

  useEffect(() => {
    if (prefersReducedMotion || !Number.isFinite(value)) {
      setDisplay(format(value));
      return;
    }

    const controls = animate(motionVal, value, {
      duration,
      ease: [0.22, 1, 0.36, 1],
      onUpdate: (latest) => {
        setDisplay(format(latest));
      },
    });

    return () => {
      controls.stop();
    };
  }, [value, duration, prefersReducedMotion, motionVal, format]);

  return <span className={className}>{display}</span>;
}
