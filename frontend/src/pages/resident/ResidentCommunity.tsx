import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';
import { Megaphone, Users, MessageCircle, BarChart2, Vote } from 'lucide-react';

export const ResidentCommunity: React.FC = () => {
  const [activeTab, setActiveTab] = useState('notices');
  const { token, societyId } = useAuth();
  
  // Notice Board state
  const [notices, setNotices] = useState<any[]>([]);
  // Discussions state
  const [discussions, setDiscussions] = useState<any[]>([]);
  // Polls state
  const [polls, setPolls] = useState<any[]>([]);
  // Meetings state
  const [meetings, setMeetings] = useState<any[]>([]);
  // Elections state
  const [elections, setElections] = useState<any[]>([]);
  
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (activeTab === 'notices') fetchNotices();
    if (activeTab === 'discussions') fetchDiscussions();
    if (activeTab === 'polls') fetchPolls();
    if (activeTab === 'meetings') fetchMeetings();
    if (activeTab === 'elections') fetchElections();
  }, [activeTab]);

  const fetchNotices = async () => {
    setLoading(true);
    try {
      const res = await fetch('/api/community/notices', { headers: { 'Authorization': `Bearer ${token}` } });
      if (res.ok) setNotices(await res.json());
    } catch (e) { console.error(e); } finally { setLoading(false); }
  };

  const fetchDiscussions = async () => {
    setLoading(true);
    try {
      const res = await fetch('/api/community/discussions', { headers: { 'Authorization': `Bearer ${token}` } });
      if (res.ok) setDiscussions(await res.json());
    } catch (e) { console.error(e); } finally { setLoading(false); }
  };
  
  const fetchPolls = async () => {
    setLoading(true);
    try {
      const res = await fetch('/api/community/polls', { headers: { 'Authorization': `Bearer ${token}` } });
      if (res.ok) setPolls(await res.json());
    } catch (e) { console.error(e); } finally { setLoading(false); }
  };

  const fetchMeetings = async () => {
    setLoading(true);
    try {
      const res = await fetch('/api/community/meetings', { headers: { 'Authorization': `Bearer ${token}` } });
      if (res.ok) setMeetings(await res.json());
    } catch (e) { console.error(e); } finally { setLoading(false); }
  };

  const fetchElections = async () => {
    setLoading(true);
    try {
      const res = await fetch('/api/community/elections', { headers: { 'Authorization': `Bearer ${token}` } });
      if (res.ok) setElections(await res.json());
    } catch (e) { console.error(e); } finally { setLoading(false); }
  };

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] bg-[var(--color-neutral-50)]">
        <h2 className="text-xl font-semibold text-[var(--color-neutral-900)]">Community</h2>
        <div className="flex space-x-6 mt-4 border-b border-[var(--color-neutral-200)]">
          <button 
            className={`pb-2 flex items-center gap-2 ${activeTab === 'notices' ? 'border-b-2 border-blue-600 text-blue-600' : 'text-gray-500 hover:text-gray-700'}`}
            onClick={() => setActiveTab('notices')}
          >
            <Megaphone size={18} /> Notice Board
          </button>
          <button 
            className={`pb-2 flex items-center gap-2 ${activeTab === 'meetings' ? 'border-b-2 border-blue-600 text-blue-600' : 'text-gray-500 hover:text-gray-700'}`}
            onClick={() => setActiveTab('meetings')}
          >
            <Users size={18} /> Meetings
          </button>
          <button 
            className={`pb-2 flex items-center gap-2 ${activeTab === 'discussions' ? 'border-b-2 border-blue-600 text-blue-600' : 'text-gray-500 hover:text-gray-700'}`}
            onClick={() => setActiveTab('discussions')}
          >
            <MessageCircle size={18} /> Discussions
          </button>
          <button 
            className={`pb-2 flex items-center gap-2 ${activeTab === 'polls' ? 'border-b-2 border-blue-600 text-blue-600' : 'text-gray-500 hover:text-gray-700'}`}
            onClick={() => setActiveTab('polls')}
          >
            <BarChart2 size={18} /> Polls
          </button>
          <button 
            className={`pb-2 flex items-center gap-2 ${activeTab === 'elections' ? 'border-b-2 border-blue-600 text-blue-600' : 'text-gray-500 hover:text-gray-700'}`}
            onClick={() => setActiveTab('elections')}
          >
            <Vote size={18} /> Elections
          </button>
        </div>
      </div>

      <div className="p-6">
        {loading ? (
          <div className="text-center py-8 text-gray-500">Loading...</div>
        ) : (
          <>
            {activeTab === 'notices' && (
              <div className="space-y-4">
                {notices.length === 0 ? <p className="text-gray-500">No active notices.</p> : notices.map(n => (
                  <div key={n.id} className="p-4 border rounded-lg hover:shadow-sm transition-shadow">
                    <h3 className="font-semibold text-lg flex items-center gap-2">
                        {n.title}
                        {n.isUrgent && <span className="bg-red-100 text-red-700 text-xs px-2 py-0.5 rounded">URGENT</span>}
                    </h3>
                    <p className="text-sm text-gray-500 mb-2">{new Date(n.createdAt).toLocaleDateString()}</p>
                    <p className="text-gray-700 whitespace-pre-wrap">{n.body}</p>
                  </div>
                ))}
              </div>
            )}

            {activeTab === 'meetings' && (
              <div className="space-y-4">
                {meetings.length === 0 ? <p className="text-gray-500">No scheduled meetings.</p> : meetings.map(m => (
                  <div key={m.id} className="p-4 border rounded-lg hover:shadow-sm transition-shadow">
                    <h3 className="font-semibold text-lg">{m.title}</h3>
                    <p className="text-sm text-gray-500 mb-2">
                        {new Date(m.scheduledTime).toLocaleString()} | Location: {m.location}
                    </p>
                    <p className="text-gray-700">{m.description}</p>
                  </div>
                ))}
              </div>
            )}

            {activeTab === 'discussions' && (
              <div className="space-y-4">
                {discussions.length === 0 ? <p className="text-gray-500">No active discussions.</p> : discussions.map(d => (
                  <div key={d.id} className="p-4 border rounded-lg hover:shadow-sm transition-shadow">
                    <h3 className="font-semibold text-lg">{d.title}</h3>
                    <p className="text-sm text-gray-500 mb-2">By {d.authorName} on {new Date(d.createdAt).toLocaleDateString()}</p>
                    <p className="text-gray-700">{d.body}</p>
                  </div>
                ))}
              </div>
            )}

            {activeTab === 'polls' && (
              <div className="space-y-4">
                {polls.length === 0 ? <p className="text-gray-500">No active polls.</p> : polls.map(p => (
                  <div key={p.id} className="p-4 border rounded-lg hover:shadow-sm transition-shadow">
                    <h3 className="font-semibold text-lg">{p.question}</h3>
                    <div className="mt-4 space-y-2">
                        {p.options && p.options.map((opt: any) => (
                            <button key={opt.id} className="w-full text-left p-3 border rounded hover:bg-gray-50">
                                {opt.optionText}
                            </button>
                        ))}
                    </div>
                  </div>
                ))}
              </div>
            )}

            {activeTab === 'elections' && (
              <div className="space-y-4">
                {elections.length === 0 ? <p className="text-gray-500">No active elections.</p> : elections.map(e => (
                  <div key={e.id} className="p-4 border rounded-lg hover:shadow-sm transition-shadow">
                    <h3 className="font-semibold text-lg">{e.title}</h3>
                    <p className="text-sm text-gray-500 mb-2">Status: {e.status}</p>
                    <p className="text-gray-700">{e.description}</p>
                  </div>
                ))}
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
};
