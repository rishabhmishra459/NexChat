import React from 'react';
import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import {
  MessageSquare,
  Phone,
  Sparkles,
  User,
  Settings,
  Shield,
  LayoutDashboard,
  LogOut,
  Moon,
  Sun,
} from 'lucide-react';
import { useAuthStore } from '../store/authStore';
import { Avatar } from '../components/Avatar';
import { api } from '../services/api';

export const AppLayout: React.FC = () => {
  const { user, clearAuth, theme, toggleTheme } = useAuthStore();
  const navigate = useNavigate();
  const isAdmin = user?.roles?.includes('ROLE_ADMIN');

  const handleLogout = async () => {
    try {
      await api.post('/auth/logout');
    } catch {
    }
    clearAuth();
    navigate('/login');
  };

  const navItems = [
    { to: '/chat', icon: MessageSquare, label: 'Chats' },
    { to: '/calls', icon: Phone, label: 'Calls' },
    { to: '/ai', icon: Sparkles, label: 'AI Studio' },
    { to: '/profile', icon: User, label: 'Profile' },
    { to: '/settings', icon: Settings, label: 'Settings' },
    { to: '/security', icon: Shield, label: 'Security' },
    ...(isAdmin ? [{ to: '/admin', icon: LayoutDashboard, label: 'Admin' }] : []),
  ];

  return (
    <div className="h-screen flex bg-slate-100 dark:bg-[#070b0e] text-slate-900 dark:text-slate-100 overflow-hidden">
      <aside className="w-18 shrink-0 flex flex-col items-center justify-between py-4 border-r border-slate-200 dark:border-white/[0.07] bg-white dark:bg-[#0c1218]">
        <div className="flex flex-col items-center gap-6">
          <div className="h-10 w-10 rounded-xl gradient-brand flex items-center justify-center glow-brand transition-transform hover:scale-105">
            <Sparkles className="h-5 w-5 text-white" />
          </div>

          <nav className="flex flex-col gap-2">
            {navItems.map(({ to, icon: Icon, label }) => (
              <NavLink
                key={to}
                to={to}
                title={label}
                className={({ isActive }) =>
                  `h-11 w-11 rounded-xl flex items-center justify-center transition-all duration-150 ${
                    isActive
                      ? 'gradient-brand text-white glow-brand scale-105'
                      : 'text-slate-500 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-teal-500/10 hover:text-teal-500 dark:hover:text-teal-300'
                  }`
                }
              >
                <Icon className="h-5 w-5" />
              </NavLink>
            ))}
          </nav>
        </div>

        <div className="flex flex-col items-center gap-3">
          <button
            onClick={toggleTheme}
            title="Toggle theme"
            className="h-10 w-10 rounded-xl flex items-center justify-center text-slate-500 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-teal-500/10 hover:text-teal-400 transition"
          >
            {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
          </button>
          <Avatar name={user?.displayName || 'User'} src={user?.avatarUrl} size="sm" online />
          <button
            onClick={handleLogout}
            title="Sign out"
            className="h-10 w-10 rounded-xl flex items-center justify-center text-slate-500 hover:text-rose-400 hover:bg-rose-500/10 transition"
          >
            <LogOut className="h-4 w-4" />
          </button>
        </div>
      </aside>

      <main className="flex-1 min-w-0 overflow-hidden">
        <Outlet />
      </main>
    </div>
  );
};
