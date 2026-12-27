import React from 'react';

interface AvatarProps {
  name: string;
  src?: string | null;
  online?: boolean;
  size?: 'sm' | 'md' | 'lg';
  isAi?: boolean;
}

export const Avatar: React.FC<AvatarProps> = ({ name, src, online, size = 'md', isAi }) => {
  const sizes = {
    sm: 'h-8 w-8 text-xs',
    md: 'h-10 w-10 text-sm',
    lg: 'h-14 w-14 text-lg',
  };
  const initials = (name || '?')
    .split(' ')
    .map((p) => p[0])
    .join('')
    .slice(0, 2)
    .toUpperCase();

  return (
    <div className={`relative shrink-0 ${sizes[size]}`}>
      {src ? (
        <img src={src} alt={name} className="h-full w-full rounded-full object-cover ring-2 ring-white/10" />
      ) : (
        <div
          className={`flex h-full w-full items-center justify-center rounded-full font-semibold text-white ring-2 ring-white/10 ${
            isAi ? 'gradient-brand' : 'bg-gradient-to-br from-indigo-500 to-purple-600'
          }`}
        >
          {isAi ? 'AI' : initials}
        </div>
      )}
      {online !== undefined && (
        <span
          className={`absolute bottom-0 right-0 h-2.5 w-2.5 rounded-full ring-2 ring-slate-900 ${
            online ? 'bg-emerald-400' : 'bg-slate-500'
          }`}
        />
      )}
    </div>
  );
};
